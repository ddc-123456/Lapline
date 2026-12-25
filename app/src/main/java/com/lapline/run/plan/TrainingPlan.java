package com.lapline.run.plan;

import com.lapline.run.engine.PlanSegment;
import com.lapline.run.engine.RunConfig;
import com.lapline.run.engine.TargetType;

import java.util.ArrayList;
import java.util.List;

/** A training plan: one goal (distance or duration) and typed segments with optional pace targets. */
public final class TrainingPlan {
    public long id;
    public String name = "";
    public TargetType targetType = TargetType.DISTANCE;
    /** Metres for DISTANCE, seconds for DURATION. */
    public double targetValue;
    public double announceIntervalM = 1000.0;
    public int[] countdownThresholdsM = RunConfig.DEFAULT_COUNTDOWN_M.clone();
    /** Segment value is metres for DISTANCE plans and seconds for DURATION plans. */
    public final List<PlanSegment> segments = new ArrayList<>();
    /** Canonical JSON snapshot as generated/last saved. */
    public String rawJson;
    /** Non-empty when the AI asked a follow-up question instead of producing a plan. */
    public String clarification;
    public long createdAtMs;
    public long updatedAtMs;

    public RunConfig toRunConfig() {
        return new RunConfig(targetType, targetValue, announceIntervalM, countdownThresholdsM,
                new ArrayList<>(segments), name);
    }

    public TrainingPlan copy() {
        TrainingPlan p = new TrainingPlan();
        p.id = id;
        p.name = name;
        p.targetType = targetType;
        p.targetValue = targetValue;
        p.announceIntervalM = announceIntervalM;
        p.countdownThresholdsM = countdownThresholdsM == null ? new int[0] : countdownThresholdsM.clone();
        p.segments.addAll(segments);
        p.rawJson = rawJson;
        p.clarification = clarification;
        p.createdAtMs = createdAtMs;
        p.updatedAtMs = updatedAtMs;
        return p;
    }
}
