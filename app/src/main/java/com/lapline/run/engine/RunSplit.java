package com.lapline.run.engine;

public final class RunSplit {
    public final int index;
    public final double distanceM;
    public final long durationMs;
    public final double paceSecPerKm;

    public RunSplit(int index, double distanceM, long durationMs, double paceSecPerKm) {
        this.index = index;
        this.distanceM = distanceM;
        this.durationMs = durationMs;
        this.paceSecPerKm = paceSecPerKm;
    }
}
