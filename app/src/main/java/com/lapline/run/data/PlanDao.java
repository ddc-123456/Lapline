package com.lapline.run.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface PlanDao {
    @Query("SELECT * FROM plan ORDER BY updatedAtMs DESC")
    LiveData<List<PlanEntity>> observeAll();

    @Query("SELECT * FROM plan WHERE id = :id")
    PlanEntity findById(long id);

    @Insert
    long insert(PlanEntity plan);

    @Update
    int update(PlanEntity plan);

    @Query("DELETE FROM plan WHERE id = :id")
    int delete(long id);
}
