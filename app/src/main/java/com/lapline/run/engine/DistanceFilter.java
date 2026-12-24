package com.lapline.run.engine;

public final class DistanceFilter {
    private DistanceFilter() {}

    /**
     * A location fix is accepted when its accuracy is usable and it is not out of order.
     */
    public static boolean acceptAccuracy(TrackPoint p) {
        return p != null && p.accuracy > 0 && p.accuracy <= RunConstants.MAX_ACCURACY_M;
    }

    /**
     * Whether the candidate should be accumulated against the previous accepted point.
     * Rejects jumps that imply an impossible speed.
     */
    public static boolean acceptStep(TrackPoint prev, TrackPoint next) {
        if (prev == null) return true;
        double dist = GeoUtil.distanceMeters(prev.lat, prev.lng, next.lat, next.lng);
        if (dist < RunConstants.MIN_STEP_DISTANCE_M) return false;
        long dt = next.timeMs - prev.timeMs;
        if (dt <= 0) return false;
        double speed = dist / (dt / 1000.0);
        return speed <= RunConstants.MAX_SPEED_MPS;
    }
}
