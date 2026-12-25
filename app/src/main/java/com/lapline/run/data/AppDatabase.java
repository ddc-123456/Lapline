package com.lapline.run.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {RunRecord.class, RunSplitEntity.class, PlanEntity.class},
        version = 2, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {
    private static volatile AppDatabase instance;

    public abstract RunRecordDao runRecordDao();

    public abstract PlanDao planDao();

    /** v1 -> v2: adds the training plan table and the plan name on run records. */
    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS `plan` ("
                    + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`name` TEXT, "
                    + "`targetType` TEXT, "
                    + "`targetValue` REAL NOT NULL, "
                    + "`announceIntervalM` REAL NOT NULL, "
                    + "`countdownCsv` TEXT, "
                    + "`json` TEXT, "
                    + "`createdAtMs` INTEGER NOT NULL, "
                    + "`updatedAtMs` INTEGER NOT NULL)");
            db.execSQL("ALTER TABLE `run_record` ADD COLUMN `planName` TEXT");
        }
    };

    public static AppDatabase get(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    "lapline.db")
                            .addMigrations(MIGRATION_1_2)
                            .build();
                }
            }
        }
        return instance;
    }
}
