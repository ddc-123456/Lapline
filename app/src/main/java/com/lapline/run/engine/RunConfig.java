package com.lapline.run.engine;

public final class RunConfig {
    public final TargetType targetType;
    public final double targetValue;

    public RunConfig(TargetType targetType, double targetValue) {
        if (targetType == null) throw new IllegalArgumentException("targetType");
        if (targetType == TargetType.DISTANCE && (targetValue < 500 || targetValue > 100000)) {
            throw new IllegalArgumentException("distance target out of range");
        }
        if (targetType == TargetType.DURATION && (targetValue < 300 || targetValue > 36000)) {
            throw new IllegalArgumentException("duration target out of range");
        }
        this.targetType = targetType;
        this.targetValue = targetValue;
    }

    public static RunConfig distanceKm(double km) {
        return new RunConfig(TargetType.DISTANCE, km * 1000.0);
    }

    public static RunConfig durationMinutes(int minutes) {
        return new RunConfig(TargetType.DURATION, minutes * 60.0);
    }
}
