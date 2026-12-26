package com.lapline.run.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class RunConfig {
    public static final int[] DEFAULT_COUNTDOWN_M = {500, 400, 300, 200, 100};
    public static final double PACE_MIN_SEC_PER_KM = 150.0;
    public static final double PACE_MAX_SEC_PER_KM = 900.0;
    /** Slow-down tolerance: deviation beyond this many seconds/km counts as off-pace. */
    public static final double PACE_TOLERANCE_SEC = 20.0;
    /** Off-pace must persist this long before a reminder is spoken. */
    public static final long PACE_SUSTAIN_MS = 10000L;
    /** Minimum gap between two slow-down reminders while still off-pace. */
    public static final long PACE_COOLDOWN_MS = 30000L;
    /** Time back within tolerance before the "recovered" encouragement is spoken. */
    public static final long PACE_RECOVER_MS = 3000L;

    public final TargetType targetType;
    public final double targetValue;
    /** Distance between progress announcements in metres (100–5000; e.g. 1000, 500, 333.33, 200, 100). */
    public final double announceIntervalM;
    /** Remaining-distance thresholds (metres) announced in the final kilometre. */
    public final int[] countdownThresholdsM;
    /** Segments of a training plan; empty means a single implicit segment with no pace target. */
    public final List<PlanSegment> segments;
    /** Name of the training plan in use, or null for a plain goal run. */
    public final String planName;

    public RunConfig(TargetType targetType, double targetValue) {
        this(targetType, targetValue, 1000.0, DEFAULT_COUNTDOWN_M);
    }

    public RunConfig(TargetType targetType, double targetValue, double announceIntervalM) {
        this(targetType, targetValue, announceIntervalM, DEFAULT_COUNTDOWN_M);
    }

    public RunConfig(TargetType targetType, double targetValue, double announceIntervalM,
                     int[] countdownThresholdsM) {
        this(targetType, targetValue, announceIntervalM, countdownThresholdsM, null, null);
    }

    public RunConfig(TargetType targetType, double targetValue, double announceIntervalM,
                     int[] countdownThresholdsM, List<PlanSegment> segments, String planName) {
        if (targetType == null) throw new IllegalArgumentException("targetType");
        if (targetType == TargetType.DISTANCE && (targetValue < 500 || targetValue > 100000)) {
            throw new IllegalArgumentException("distance target out of range");
        }
        if (targetType == TargetType.DURATION && (targetValue < 300 || targetValue > 36000)) {
            throw new IllegalArgumentException("duration target out of range");
        }
        if (announceIntervalM < 100 || announceIntervalM > 5000) {
            throw new IllegalArgumentException("announce interval out of range");
        }
        this.targetType = targetType;
        this.targetValue = targetValue;
        this.announceIntervalM = announceIntervalM;
        this.countdownThresholdsM = countdownThresholdsM == null ? new int[0] : countdownThresholdsM.clone();
        this.planName = (planName == null || planName.trim().isEmpty()) ? null : planName.trim();

        List<PlanSegment> copy = new ArrayList<>();
        if (segments != null && !segments.isEmpty()) {
            double sum = 0;
            for (int i = 0; i < segments.size(); i++) {
                PlanSegment seg = segments.get(i);
                if (seg == null || seg.value <= 0) throw new IllegalArgumentException("segment value");
                if (seg.paceSecPerKm > 0
                        && (seg.paceSecPerKm < PACE_MIN_SEC_PER_KM || seg.paceSecPerKm > PACE_MAX_SEC_PER_KM)) {
                    throw new IllegalArgumentException("segment pace out of range");
                }
                copy.add(seg);
                sum += seg.value;
            }
            if (segments.size() > 20) throw new IllegalArgumentException("too many segments");
            if (Math.abs(sum - targetValue) > 1.0) {
                throw new IllegalArgumentException("segments do not add up to target");
            }
        }
        this.segments = Collections.unmodifiableList(copy);
    }

    public boolean hasSegments() {
        return !segments.isEmpty();
    }

    public int segmentCount() {
        return segments.isEmpty() ? 1 : segments.size();
    }

    /** Segment at the given 0-based index, or null when the plan has no segments. */
    public PlanSegment segment(int index) {
        if (segments.isEmpty()) return null;
        int clamped = Math.max(0, Math.min(segments.size() - 1, index));
        return segments.get(clamped);
    }

    public static RunConfig distanceKm(double km) {
        return new RunConfig(TargetType.DISTANCE, km * 1000.0);
    }

    public static RunConfig durationMinutes(int minutes) {
        return new RunConfig(TargetType.DURATION, minutes * 60.0);
    }
}
