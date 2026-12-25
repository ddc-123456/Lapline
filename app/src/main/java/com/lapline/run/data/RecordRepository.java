package com.lapline.run.data;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.lapline.run.engine.RunSnapshot;
import com.lapline.run.engine.RunSplit;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Writes and reads run records on a background thread. */
public final class RecordRepository {
    public interface Callback<T> {
        void onResult(T value);
    }

    private static volatile RecordRepository instance;

    private final AppDatabase db;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private RecordRepository(AppDatabase db) {
        this.db = db;
    }

    public static RecordRepository get(Context context) {
        if (instance == null) {
            synchronized (RecordRepository.class) {
                if (instance == null) instance = new RecordRepository(AppDatabase.get(context));
            }
        }
        return instance;
    }

    public LiveData<List<RunRecord>> records() {
        return db.runRecordDao().observeAll();
    }

    public void save(RunSnapshot snapshot, long startTimeMs, long endTimeMs, Callback<Long> onDone) {
        io.execute(() -> {
            long id = insert(snapshot, startTimeMs, endTimeMs);
            if (onDone != null) onDone.onResult(id);
        });
    }

    public void find(long id, Callback<RunRecord> callback) {
        io.execute(() -> callback.onResult(db.runRecordDao().findById(id)));
    }

    public void splits(long recordId, Callback<List<RunSplitEntity>> callback) {
        io.execute(() -> callback.onResult(db.runRecordDao().findSplits(recordId)));
    }

    public void delete(long id) {
        io.execute(() -> db.runRecordDao().deleteRecord(id));
    }

    /** Clears every saved run. Segments go away via the foreign key cascade. */
    public void clearAll() {
        io.execute(() -> db.runInTransaction(() -> {
            db.runRecordDao().deleteAllSplits();
            db.runRecordDao().deleteAllRecords();
        }));
    }

    private long insert(RunSnapshot s, long startTimeMs, long endTimeMs) {
        RunRecord r = new RunRecord();
        r.startTimeMs = startTimeMs;
        r.endTimeMs = endTimeMs;
        r.targetType = s.goalType.name();
        r.targetValue = s.goalValue;
        r.goalAchieved = s.goalAchieved;
        r.durationMs = s.elapsedMs;
        r.distanceM = s.distanceM;
        r.avgPaceSecPerKm = s.avgPaceSecPerKm;
        r.avgCadenceSpm = s.avgCadenceSpm;
        r.maxCadenceSpm = s.maxCadenceSpm;
        r.totalSteps = s.totalSteps;
        r.polyline = PolylineCodec.encode(s.track);
        r.planName = s.planName;

        db.beginTransaction();
        try {
            long id = db.runRecordDao().insertRecord(r);
            for (RunSplit sp : s.splits) {
                RunSplitEntity e = new RunSplitEntity();
                e.recordId = id;
                e.index = sp.index;
                e.distanceM = sp.distanceM;
                e.durationMs = sp.durationMs;
                e.paceSecPerKm = sp.paceSecPerKm;
                db.runRecordDao().insertSplit(e);
            }
            db.setTransactionSuccessful();
            return id;
        } finally {
            db.endTransaction();
        }
    }
}
