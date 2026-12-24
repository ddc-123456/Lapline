package com.lapline.run.data;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "run_split",
        foreignKeys = @ForeignKey(entity = RunRecord.class,
                parentColumns = "id", childColumns = "recordId",
                onDelete = ForeignKey.CASCADE),
        indices = {@Index("recordId")})
public class RunSplitEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long recordId;
    public int index;
    public double distanceM;
    public long durationMs;
    public double paceSecPerKm;
}
