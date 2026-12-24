package com.lapline.run.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface RunRecordDao {
    @Insert
    long insertRecord(RunRecord record);

    @Insert
    long insertSplit(RunSplitEntity split);

    @Query("SELECT * FROM run_record ORDER BY startTimeMs DESC")
    LiveData<List<RunRecord>> observeAll();

    @Query("SELECT * FROM run_record WHERE id = :id")
    RunRecord findById(long id);

    @Query("SELECT * FROM run_split WHERE recordId = :recordId ORDER BY `index` ASC")
    List<RunSplitEntity> findSplits(long recordId);

    @Query("DELETE FROM run_record WHERE id = :id")
    int deleteRecord(long id);

    @Query("DELETE FROM run_split")
    void deleteAllSplits();

    @Query("DELETE FROM run_record")
    void deleteAllRecords();
}
