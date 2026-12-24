package com.lapline.run.engine;

public final class TrackPoint {
    public final double lat;
    public final double lng;
    public final float accuracy;
    public final long timeMs;
    public final float speedMps;

    public TrackPoint(double lat, double lng, float accuracy, long timeMs, float speedMps) {
        this.lat = lat;
        this.lng = lng;
        this.accuracy = accuracy;
        this.timeMs = timeMs;
        this.speedMps = speedMps;
    }
}
