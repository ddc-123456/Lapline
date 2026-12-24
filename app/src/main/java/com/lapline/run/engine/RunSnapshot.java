package com.lapline.run.engine;

import java.util.Collections;
import java.util.List;

public final class RunSnapshot {
    public final RunState state;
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
        this.state = state;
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
    }
}
