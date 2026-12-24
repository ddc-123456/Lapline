package com.lapline.run.engine;

public final class RunConstants {
    public static final double MAX_ACCURACY_M = 30;
    public static final double MIN_STEP_DISTANCE_M = 2.0;
    public static final double MAX_SPEED_MPS = 10.0;
    public static final long PACE_WINDOW_MS = 20000;
    public static final long PACE_MIN_WINDOW_MS = 5000;
    public static final double PACE_MIN_DISTANCE_M = 10.0;
    public static final long CADENCE_WINDOW_MS = 15000;
    public static final long GPS_LOST_AFTER_MS = 15000;
    public static final double KM_SPLIT_M = 1000.0;
    public static final long GPS_TICK_MS = 1000;

    private RunConstants() {}
}
