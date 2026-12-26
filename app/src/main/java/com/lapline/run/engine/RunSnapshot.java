package com.lapline.run.engine;

import java.util.Collections;
import java.util.List;

public final class RunSnapshot {
    public final RunState state;
    /** False while the running screen is paused before the run has actually started. */
    public final boolean started;
    /** Increments for every new run; lets the UI tell a stale finished snapshot from a fresh session. */
    public final int sessionId;
    public final long elapsedMs;
    public final double distanceM;
    public final double currentPaceSecPerKm;
    public final double avgPaceSecPerKm;
    public final float currentSpeedMps;
    public final int cadenceSpm;
    public final int avgCadenceSpm;
    public final int maxCadenceSpm;
    public final int totalSteps;
    public final TargetType goalType;
    public final double goalValue;
    public final float progress;
    public final double remaining;
    public final boolean goalAchieved;
    public final GpsState gpsState;
    public final double lastLat;
    public final double lastLng;
    public final List<TrackPoint> track;
    public final List<RunSplit> splits;
    /** 0-based index of the current plan segment (0 when no segments). */
    public final int segmentIndex;
    /** Number of plan segments (1 when no segments). */
    public final int segmentCount;
    /** Target pace of the current segment in sec/km; <= 0 when the segment has no pace target. */
    public final double segmentTargetPaceSecPerKm;
    /** Name of the training plan in use, or null for a plain goal run. */
    public final String planName;
    /** Plan segments, empty for a plain goal run. */
    public final List<PlanSegment> planSegments;

    public RunSnapshot(
            RunState state,
            long elapsedMs,
            double distanceM,
            double currentPaceSecPerKm,
            double avgPaceSecPerKm,
            float currentSpeedMps,
            int cadenceSpm,
            int avgCadenceSpm,
            int maxCadenceSpm,
            int totalSteps,
            TargetType goalType,
            double goalValue,
            float progress,
            double remaining,
            boolean goalAchieved,
            GpsState gpsState,
            double lastLat,
            double lastLng,
            List<TrackPoint> track,
            List<RunSplit> splits) {
        this(state, elapsedMs, distanceM, currentPaceSecPerKm, avgPaceSecPerKm, currentSpeedMps,
                cadenceSpm, avgCadenceSpm, maxCadenceSpm, totalSteps, goalType, goalValue,
                progress, remaining, goalAchieved, gpsState, lastLat, lastLng, track, splits,
                0, 1, -1, null, null, true);
    }

    public RunSnapshot(
            RunState state,
            long elapsedMs,
            double distanceM,
            double currentPaceSecPerKm,
            double avgPaceSecPerKm,
            float currentSpeedMps,
            int cadenceSpm,
            int avgCadenceSpm,
            int maxCadenceSpm,
            int totalSteps,
            TargetType goalType,
            double goalValue,
            float progress,
            double remaining,
            boolean goalAchieved,
            GpsState gpsState,
            double lastLat,
            double lastLng,
            List<TrackPoint> track,
            List<RunSplit> splits,
            int segmentIndex,
            int segmentCount,
            double segmentTargetPaceSecPerKm,
            String planName) {
        this(state, elapsedMs, distanceM, currentPaceSecPerKm, avgPaceSecPerKm, currentSpeedMps,
                cadenceSpm, avgCadenceSpm, maxCadenceSpm, totalSteps, goalType, goalValue,
                progress, remaining, goalAchieved, gpsState, lastLat, lastLng, track, splits,
                segmentIndex, segmentCount, segmentTargetPaceSecPerKm, planName, null, true);
    }

    public RunSnapshot(
            RunState state,
            long elapsedMs,
            double distanceM,
            double currentPaceSecPerKm,
            double avgPaceSecPerKm,
            float currentSpeedMps,
            int cadenceSpm,
            int avgCadenceSpm,
            int maxCadenceSpm,
            int totalSteps,
            TargetType goalType,
            double goalValue,
            float progress,
            double remaining,
            boolean goalAchieved,
            GpsState gpsState,
            double lastLat,
            double lastLng,
            List<TrackPoint> track,
            List<RunSplit> splits,
            int segmentIndex,
            int segmentCount,
            double segmentTargetPaceSecPerKm,
            String planName,
            List<PlanSegment> planSegments) {
        this(state, elapsedMs, distanceM, currentPaceSecPerKm, avgPaceSecPerKm, currentSpeedMps,
                cadenceSpm, avgCadenceSpm, maxCadenceSpm, totalSteps, goalType, goalValue,
                progress, remaining, goalAchieved, gpsState, lastLat, lastLng, track, splits,
                segmentIndex, segmentCount, segmentTargetPaceSecPerKm, planName, planSegments, true);
    }

    public RunSnapshot(
            RunState state,
            long elapsedMs,
            double distanceM,
            double currentPaceSecPerKm,
            double avgPaceSecPerKm,
            float currentSpeedMps,
            int cadenceSpm,
            int avgCadenceSpm,
            int maxCadenceSpm,
            int totalSteps,
            TargetType goalType,
            double goalValue,
            float progress,
            double remaining,
            boolean goalAchieved,
            GpsState gpsState,
            double lastLat,
            double lastLng,
            List<TrackPoint> track,
            List<RunSplit> splits,
            int segmentIndex,
            int segmentCount,
            double segmentTargetPaceSecPerKm,
            String planName,
            List<PlanSegment> planSegments,
            boolean started) {
        this(state, elapsedMs, distanceM, currentPaceSecPerKm, avgPaceSecPerKm, currentSpeedMps,
                cadenceSpm, avgCadenceSpm, maxCadenceSpm, totalSteps, goalType, goalValue,
                progress, remaining, goalAchieved, gpsState, lastLat, lastLng, track, splits,
                segmentIndex, segmentCount, segmentTargetPaceSecPerKm, planName, planSegments, started, 0);
    }

    public RunSnapshot(
            RunState state,
            long elapsedMs,
            double distanceM,
            double currentPaceSecPerKm,
            double avgPaceSecPerKm,
            float currentSpeedMps,
            int cadenceSpm,
            int avgCadenceSpm,
            int maxCadenceSpm,
            int totalSteps,
            TargetType goalType,
            double goalValue,
            float progress,
            double remaining,
            boolean goalAchieved,
            GpsState gpsState,
            double lastLat,
            double lastLng,
            List<TrackPoint> track,
            List<RunSplit> splits,
            int segmentIndex,
            int segmentCount,
            double segmentTargetPaceSecPerKm,
            String planName,
            List<PlanSegment> planSegments,
            boolean started,
            int sessionId) {
        this.state = state;
        this.started = started;
        this.sessionId = sessionId;
        this.elapsedMs = elapsedMs;
        this.distanceM = distanceM;
        this.currentPaceSecPerKm = currentPaceSecPerKm;
        this.avgPaceSecPerKm = avgPaceSecPerKm;
        this.currentSpeedMps = currentSpeedMps;
        this.cadenceSpm = cadenceSpm;
        this.avgCadenceSpm = avgCadenceSpm;
        this.maxCadenceSpm = maxCadenceSpm;
        this.totalSteps = totalSteps;
        this.goalType = goalType;
        this.goalValue = goalValue;
        this.progress = progress;
        this.remaining = remaining;
        this.goalAchieved = goalAchieved;
        this.gpsState = gpsState;
        this.lastLat = lastLat;
        this.lastLng = lastLng;
        this.track = Collections.unmodifiableList(track);
        this.splits = Collections.unmodifiableList(splits);
        this.segmentIndex = segmentIndex;
        this.segmentCount = segmentCount;
        this.segmentTargetPaceSecPerKm = segmentTargetPaceSecPerKm;
        this.planName = planName;
        this.planSegments = planSegments == null
                ? Collections.emptyList() : Collections.unmodifiableList(planSegments);
    }
}
