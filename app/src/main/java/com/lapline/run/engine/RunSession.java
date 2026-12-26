package com.lapline.run.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * The running engine. Pure Java, no Android types.
 * Inputs: location fixes, step events, and a monotonic clock (ms).
 * Outputs: immutable RunSnapshot and Announcement lists.
 */
public final class RunSession {
    private static final java.util.concurrent.atomic.AtomicInteger SESSION_SEQ =
            new java.util.concurrent.atomic.AtomicInteger();

    private RunConfig config;
    private RunState state = RunState.IDLE;
    /** False while the running screen is still in its paused pre-start state. */
    private boolean started;
    /** Increments for every new run so the UI can tell a fresh session from a finished one. */
    private int sessionId;
    private final List<TrackPoint> track = new ArrayList<>();
    private final List<RunSplit> splits = new ArrayList<>();
    private double distanceM;
    private TrackPoint lastValid;
    private long elapsedRunMs;          // running time accumulated before the current segment
    private long segmentStartMs = -1;   // clock when the current RUNNING segment started
    private long lastFixWallMs = -1;
    private GpsState gpsState = GpsState.SEARCHING;
    private double lastPace = -1;
    private float lastSpeed = -1;
    private boolean goalAchieved;
    private double distAtLastSplit = 0;
    private long elapsedAtLastSplit = 0;
    private long cadenceSum;
    private int cadenceSamples;
    private int maxCadence;

    private final PaceCalculator paceCalculator = new PaceCalculator();
    private final CadenceTracker cadenceTracker = new CadenceTracker();
    private final AnnouncementEngine announcer = new AnnouncementEngine();
    private final List<Announcement> pending = new ArrayList<>();

    public synchronized void start(RunConfig config, long nowMs) {
        reset(config, nowMs);
        this.sessionId = SESSION_SEQ.incrementAndGet();
        this.started = true;
        this.state = RunState.RUNNING;
        this.segmentStartMs = nowMs;
        this.pending.add(announcer.onStart(config));
    }

    /**
     * Enters the running screen in a paused, not-yet-started state. Time, distance and
     * announcements stay at zero until the first {@link #resume(long)} starts the run.
     */
    public synchronized void prepare(RunConfig config, long nowMs) {
        reset(config, nowMs);
        this.sessionId = SESSION_SEQ.incrementAndGet();
        this.started = false;
        this.state = RunState.PAUSED;
        this.segmentStartMs = -1;
    }

    public synchronized boolean hasStarted() {
        return started;
    }

    private void reset(RunConfig config, long nowMs) {
        this.config = config;
        this.started = false;
        this.track.clear();
        this.splits.clear();
        this.distanceM = 0;
        this.lastValid = null;
        this.elapsedRunMs = 0;
        this.segmentStartMs = -1;
        this.lastFixWallMs = -1;
        this.gpsState = GpsState.SEARCHING;
        this.lastPace = -1;
        this.lastSpeed = -1;
        this.goalAchieved = false;
        this.distAtLastSplit = 0;
        this.elapsedAtLastSplit = 0;
        this.paceCalculator.clear();
        this.cadenceTracker.resetAll(nowMs);
        this.cadenceSum = 0;
        this.cadenceSamples = 0;
        this.maxCadence = 0;
        this.announcer.reset();
        this.pending.clear();
    }

    public synchronized void pause(long nowMs) {
        if (state != RunState.RUNNING) return;
        elapsedRunMs += Math.max(0, nowMs - segmentStartMs);
        segmentStartMs = -1;
        state = RunState.PAUSED;
        pending.add(announcer.onPause());
    }

    public synchronized void resume(long nowMs) {
        if (state != RunState.PAUSED) return;
        state = RunState.RUNNING;
        segmentStartMs = nowMs;
        // Do not bridge the pause gap: next accepted fix starts a new track segment.
        lastValid = null;
        paceCalculator.clear();
        cadenceTracker.resetWindow(nowMs);
        // Do not treat the paused interval as "no GPS fix" once running again.
        lastFixWallMs = nowMs;
        if (!started) {
            started = true;
            pending.add(announcer.onStart(config));
        } else {
            pending.add(announcer.onResume());
        }
    }

    public synchronized void finish(long nowMs) {
        if (state == RunState.FINISHED || state == RunState.IDLE) return;
        if (!started) {
            // Left the ready screen without ever starting: no summary, no record.
            pending.clear();
            state = RunState.FINISHED;
            return;
        }
        if (state == RunState.RUNNING) {
            elapsedRunMs += Math.max(0, nowMs - segmentStartMs);
            segmentStartMs = -1;
        }
        finishWithFinalSplit();
        state = RunState.FINISHED;
        pending.add(announcer.onFinish(snapshot(nowMs)));
    }

    /** Called when the location provider delivers a fix, even if it gets filtered out. */
    public synchronized void onLocation(TrackPoint point, long nowMs) {
        if (point == null) return;
        if (state == RunState.PAUSED && !started) {
            // Ready screen: let GPS lock and the map show the current position, without recording anything.
            if (DistanceFilter.acceptAccuracy(point)) {
                if (gpsState != GpsState.OK) gpsState = GpsState.OK;
                lastValid = point;
            }
            return;
        }
        if (state != RunState.RUNNING) return;
        if (gpsState != GpsState.OK) gpsState = GpsState.OK;
        lastFixWallMs = nowMs;
        if (!DistanceFilter.acceptAccuracy(point)) return;
        if (lastValid != null && !DistanceFilter.acceptStep(lastValid, point)) return;

        double stepDist = lastValid == null ? 0
                : GeoUtil.distanceMeters(lastValid.lat, lastValid.lng, point.lat, point.lng);
        if (stepDist > 0) {
            double prevDist = distanceM;
            double newDist = prevDist + stepDist;
            if (config.targetType == TargetType.DISTANCE && !goalAchieved && newDist >= config.targetValue) {
                goalAchieved = true;
            }
            recordSplitIfCrossed(prevDist, newDist, lastValid.timeMs, point.timeMs, nowMs);
            distanceM = newDist;
        }

        track.add(point);
        lastValid = point;
        paceCalculator.add(point.timeMs, distanceM);
        if (point.speedMps >= 0) lastSpeed = point.speedMps;
        if (config.targetType == TargetType.DURATION && currentElapsed(nowMs) >= config.targetValue * 1000.0) {
            goalAchieved = true;
        }

        RunSnapshot snap = snapshot(nowMs);
        lastPace = snap.currentPaceSecPerKm;
        pending.addAll(announcer.evaluate(snap));
    }

    /** Called on each sensor step counter delta. */
    public synchronized void onSteps(int delta, long nowMs) {
        if (state != RunState.RUNNING) return;
        cadenceTracker.addSteps(nowMs, delta);
    }

    /** Call from a 1-second ticker to advance time-based checks (duration goal, GPS lost). */
    public synchronized List<Announcement> onTick(long nowMs) {
        if (state != RunState.RUNNING) return new ArrayList<>();
        if (config.targetType == TargetType.DURATION && !goalAchieved
                && currentElapsed(nowMs) >= config.targetValue * 1000.0) {
            goalAchieved = true;
        }
        if (lastFixWallMs >= 0 && nowMs - lastFixWallMs > RunConstants.GPS_LOST_AFTER_MS) {
            gpsState = GpsState.LOST;
        }
        int currentCadence = cadenceTracker.cadenceSpm(nowMs);
        if (currentCadence > 0) {
            cadenceSum += currentCadence;
            cadenceSamples++;
            if (currentCadence > maxCadence) maxCadence = currentCadence;
        }
        pending.addAll(announcer.evaluate(snapshot(nowMs)));
        return drainPending();
    }

    public synchronized List<Announcement> drainPending() {
        List<Announcement> copy = new ArrayList<>(pending);
        pending.clear();
        return copy;
    }

    public synchronized RunSnapshot snapshot(long nowMs) {
        long elapsed = currentElapsed(nowMs);
        double pace = paceCalculator.paceSecPerKm(nowMs);
        if (pace <= 0 && lastPace > 0) pace = lastPace;
        double avgPace = distanceM >= RunConstants.PACE_MIN_DISTANCE_M && elapsed > 0
                ? (elapsed / 1000.0) / (distanceM / 1000.0) : -1;
        int cadence = cadenceTracker.cadenceSpm(nowMs);
        float progress;
        double remaining;
        if (config == null) {
            progress = 0;
            remaining = 0;
        } else if (config.targetType == TargetType.DISTANCE) {
            progress = (float) Math.min(1.0, distanceM / config.targetValue);
            remaining = Math.max(0, config.targetValue - distanceM);
        } else {
            progress = (float) Math.min(1.0, elapsed / (config.targetValue * 1000.0));
            remaining = Math.max(0, config.targetValue - elapsed / 1000.0);
        }
        double lat = lastValid != null ? lastValid.lat : Double.NaN;
        double lng = lastValid != null ? lastValid.lng : Double.NaN;
        int avgCadence = cadenceSamples > 0 ? (int) Math.round((double) cadenceSum / cadenceSamples) : 0;
        int segIndex = 0;
        int segCount = config != null ? config.segmentCount() : 1;
        double segPace = -1;
        String planName = config != null ? config.planName : null;
        List<PlanSegment> segs = config != null ? config.segments : java.util.Collections.emptyList();
        if (config != null && config.hasSegments()) {
            segIndex = currentSegmentIndex(elapsed);
            PlanSegment seg = config.segment(segIndex);
            if (seg != null) segPace = seg.paceSecPerKm;
        }
        return new RunSnapshot(
                state, elapsed, distanceM, pace, avgPace, lastSpeed,
                cadence, avgCadence, maxCadence, cadenceTracker.totalSteps(),
                config != null ? config.targetType : TargetType.DISTANCE,
                config != null ? config.targetValue : 0,
                progress, remaining, goalAchieved, gpsState,
                lat, lng,
                new ArrayList<>(track), new ArrayList<>(splits),
                segIndex, segCount, segPace, planName, segs, started, sessionId);
    }

    /** 0-based index of the plan segment containing the current progress. */
    private int currentSegmentIndex(long elapsedMs) {
        if (config == null || !config.hasSegments()) return 0;
        double progressValue = config.targetType == TargetType.DISTANCE
                ? distanceM : elapsedMs / 1000.0;
        double acc = 0;
        for (int i = 0; i < config.segments.size(); i++) {
            acc += config.segments.get(i).value;
            if (progressValue < acc) return i;
        }
        return config.segments.size() - 1;
    }

    private long currentElapsed(long nowMs) {
        if (state == RunState.RUNNING && segmentStartMs >= 0) {
            return elapsedRunMs + Math.max(0, nowMs - segmentStartMs);
        }
        return elapsedRunMs;
    }

    /** Wall-clock instant inside the current RUNNING segment -> run-clock ms. */
    private long runningClockAt(long wallMs, long nowMs) {
        long clamped = Math.max(segmentStartMs, Math.min(nowMs, wallMs));
        return elapsedRunMs + (clamped - segmentStartMs);
    }

    private void recordSplitIfCrossed(double prevDist, double newDist, long prevTimeMs, long newTimeMs, long nowMs) {
        int prevKm = (int) Math.floor(prevDist / RunConstants.KM_SPLIT_M);
        int newKm = (int) Math.floor(newDist / RunConstants.KM_SPLIT_M);
        if (newKm <= prevKm) return;
        double boundary = (prevKm + 1) * RunConstants.KM_SPLIT_M;
        double frac = (boundary - prevDist) / (newDist - prevDist);
        long prevClock = runningClockAt(prevTimeMs, nowMs);
        long newClock = runningClockAt(newTimeMs, nowMs);
        long crossClock = prevClock + Math.round((newClock - prevClock) * frac);
        double splitDist = boundary - distAtLastSplit;
        long splitDur = Math.max(0, crossClock - elapsedAtLastSplit);
        splits.add(new RunSplit(splits.size() + 1, splitDist, splitDur, paceFor(splitDist, splitDur)));
        distAtLastSplit = boundary;
        elapsedAtLastSplit = crossClock;
    }

    private void finishWithFinalSplit() {
        double remainder = distanceM - distAtLastSplit;
        if (remainder > 0.5 && remainder < RunConstants.KM_SPLIT_M) {
            long dur = Math.max(0, elapsedRunMs - elapsedAtLastSplit);
            if (dur > 0) {
                splits.add(new RunSplit(splits.size() + 1, remainder, dur, paceFor(remainder, dur)));
            }
        }
    }

    private static double paceFor(double distM, long durMs) {
        if (distM <= 0 || durMs <= 0) return -1;
        return (durMs / 1000.0) / (distM / 1000.0);
    }
}
