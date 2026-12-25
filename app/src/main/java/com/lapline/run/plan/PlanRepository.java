package com.lapline.run.plan;

import android.content.Context;

import androidx.lifecycle.LiveData;

import com.lapline.run.data.AppDatabase;
import com.lapline.run.data.PlanDao;
import com.lapline.run.data.PlanEntity;
import com.lapline.run.engine.PlanSegment;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reads and writes training plans on a background thread, mapping between entity and model. */
public final class PlanRepository {
    public interface Callback<T> {
        void onResult(T value);
    }

    private static volatile PlanRepository instance;

    private final PlanDao dao;
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private PlanRepository(PlanDao dao) {
        this.dao = dao;
    }

    public static PlanRepository get(Context context) {
        if (instance == null) {
            synchronized (PlanRepository.class) {
                if (instance == null) instance = new PlanRepository(AppDatabase.get(context).planDao());
            }
        }
        return instance;
    }

    public LiveData<List<TrainingPlan>> plans() {
        return androidx.lifecycle.Transformations.map(dao.observeAll(), this::toModels);
    }

    public void find(long id, Callback<TrainingPlan> cb) {
        io.execute(() -> cb.onResult(toModel(dao.findById(id))));
    }

    public void save(TrainingPlan plan, Callback<Long> cb) {
        io.execute(() -> {
            PlanEntity e = toEntity(plan);
            long now = System.currentTimeMillis();
            long id;
            if (plan.id > 0 && dao.findById(plan.id) != null) {
                e.id = plan.id;
                e.createdAtMs = plan.createdAtMs > 0 ? plan.createdAtMs : now;
                e.updatedAtMs = now;
                dao.update(e);
                id = plan.id;
            } else {
                e.createdAtMs = plan.createdAtMs > 0 ? plan.createdAtMs : now;
                e.updatedAtMs = now;
                id = dao.insert(e);
            }
            if (cb != null) cb.onResult(id);
        });
    }

    public void delete(long id) {
        io.execute(() -> dao.delete(id));
    }

    private List<TrainingPlan> toModels(List<PlanEntity> entities) {
        List<TrainingPlan> out = new ArrayList<>();
        if (entities == null) return out;
        for (PlanEntity e : entities) {
            TrainingPlan p = toModel(e);
            if (p != null) out.add(p);
        }
        return out;
    }

    private TrainingPlan toModel(PlanEntity e) {
        if (e == null) return null;
        TrainingPlan p;
        try {
            JSONObject o = new JSONObject(e.json == null ? "{}" : e.json);
            p = PlanJson.fromJson(o);
        } catch (JSONException ex) {
            return null;
        }
        p.id = e.id;
        p.name = e.name == null ? p.name : e.name;
        if (e.targetType != null) {
            try { p.targetType = com.lapline.run.engine.TargetType.valueOf(e.targetType); } catch (Exception ignored) { }
        }
        if (e.targetValue > 0) p.targetValue = e.targetValue;
        if (e.announceIntervalM > 0) p.announceIntervalM = e.announceIntervalM;
        p.countdownThresholdsM = parseInts(e.countdownCsv);
        p.createdAtMs = e.createdAtMs;
        p.updatedAtMs = e.updatedAtMs;
        return p;
    }

    private PlanEntity toEntity(TrainingPlan p) {
        PlanEntity e = new PlanEntity();
        e.id = p.id;
        e.name = p.name == null ? "" : p.name.trim();
        if (e.name.isEmpty()) e.name = "训练计划";
        e.targetType = p.targetType.name();
        e.targetValue = p.targetValue;
        e.announceIntervalM = p.announceIntervalM;
        e.countdownCsv = joinInts(p.countdownThresholdsM);
        // Keep the canonical JSON in sync with the model (name/goal/segments/announce).
        TrainingPlan snapshot = p.copy();
        snapshot.name = e.name;
        e.json = PlanJson.toJson(snapshot).toString();
        e.createdAtMs = p.createdAtMs;
        e.updatedAtMs = p.updatedAtMs;
        return e;
    }

    private static String joinInts(int[] values) {
        if (values == null || values.length == 0) return "";
        StringBuilder sb = new StringBuilder();
        for (int v : values) {
            if (sb.length() > 0) sb.append(',');
            sb.append(v);
        }
        return sb.toString();
    }

    private static int[] parseInts(String csv) {
        if (csv == null || csv.trim().isEmpty()) return new int[0];
        String[] parts = csv.split(",");
        List<Integer> vals = new ArrayList<>();
        for (String s : parts) {
            try {
                int v = Integer.parseInt(s.trim());
                if (v > 0) vals.add(v);
            } catch (NumberFormatException ignored) { }
        }
        int[] out = new int[vals.size()];
        for (int i = 0; i < out.length; i++) out[i] = vals.get(i);
        return out;
    }

    /** Builds a blank plan for manual creation. */
    public static TrainingPlan blank() {
        TrainingPlan p = new TrainingPlan();
        p.name = "";
        p.targetType = com.lapline.run.engine.TargetType.DISTANCE;
        p.targetValue = 5000;
        p.segments.add(new PlanSegment(5000, 0));
        p.rawJson = PlanJson.toJson(p).toString();
        return p;
    }
}
