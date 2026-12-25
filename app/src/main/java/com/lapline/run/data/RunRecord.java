package com.lapline.run.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "run_record")
public class RunRecord {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long startTimeMs;
    public long endTimeMs;
    public String targetType;
    public double targetValue;
    public boolean goalAchieved;
    public long durationMs;
    public double distanceM;
    public double avgPaceSecPerKm;
    public int avgCadenceSpm;
    public int maxCadenceSpm;
    public int totalSteps;
    public String polyline;
    /** Name of the training plan used, or null for a plain goal run (added in v2). */
    public String planName;
}
