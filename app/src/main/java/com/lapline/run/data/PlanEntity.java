package com.lapline.run.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "plan")
public class PlanEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String name;
    /** DISTANCE or DURATION. */
    public String targetType;
    /** Metres for DISTANCE, seconds for DURATION. */
    public double targetValue;
    public double announceIntervalM;
    /** Comma-separated remaining-distance thresholds, descending (e.g. "500,400,300,200,100"). */
    public String countdownCsv;
    /** Canonical plan JSON (contains goals, segments, announce settings). */
    public String json;
    public long createdAtMs;
    public long updatedAtMs;
}
