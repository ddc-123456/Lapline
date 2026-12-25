package com.lapline.run.engine;

/** One segment of a training plan: distance (metres) or duration (seconds), with an optional target pace. */
public final class PlanSegment {
    public final double value;
    /** Target pace in seconds per km; <= 0 means no pace target for this segment. */
    public final double paceSecPerKm;

    public PlanSegment(double value, double paceSecPerKm) {
        this.value = value;
        this.paceSecPerKm = paceSecPerKm;
    }
}
