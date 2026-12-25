package com.lapline.run.plan;

import com.lapline.run.engine.RunConfig;
import com.lapline.run.engine.TargetType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Validation rules shared by the AI preview, the editor and plan loading. Error messages are user-facing Chinese. */
public final class PlanValidator {
    public static final int MAX_NAME_LEN = 30;
    public static final int MAX_SEGMENTS = 20;
    public static final double MIN_SEGMENT_DISTANCE_M = 100.0;
    public static final double MIN_SEGMENT_DURATION_SEC = 30.0;

    private PlanValidator() {}

    public static List<String> validate(TrainingPlan p) {
        List<String> errors = new ArrayList<>();
        if (p == null) {
            errors.add("计划为空");
            return errors;
        }
        if (p.clarification != null && !p.clarification.trim().isEmpty()) {
            errors.add("还需要补充信息");
            return errors;
        }
        String name = p.name == null ? "" : p.name.trim();
        if (name.isEmpty()) {
            errors.add("计划名称不能为空");
        } else if (name.length() > MAX_NAME_LEN) {
            errors.add("计划名称最多 " + MAX_NAME_LEN + " 个字");
        }
        if (p.targetType == null) {
            errors.add("请选择目标类型");
            return errors;
        }
        if (p.targetType == TargetType.DISTANCE) {
            if (p.targetValue < 500 || p.targetValue > 100000) {
                errors.add("距离目标需在 0.5–100 公里之间");
            }
        } else {
            if (p.targetValue < 300 || p.targetValue > 36000) {
                errors.add("时长目标需在 5–600 分钟之间");
            }
        }
        if (p.announceIntervalM < 100 || p.announceIntervalM > 5000) {
            errors.add("播报间隔需在 100–5000 米之间");
        }
        if (p.countdownThresholdsM != null) {
            for (int v : p.countdownThresholdsM) {
                if (v <= 0 || v > 5000) {
                    errors.add("倒数播报距离需在 1–5000 米之间");
                    break;
                }
            }
        }
        if (p.segments.isEmpty()) {
            errors.add("至少需要一个分段");
            return errors;
        }
        if (p.segments.size() > MAX_SEGMENTS) {
            errors.add("分段最多 " + MAX_SEGMENTS + " 段");
        }
        double sum = 0;
        boolean sumValid = true;
        for (int i = 0; i < p.segments.size(); i++) {
            var seg = p.segments.get(i);
            int no = i + 1;
            if (seg == null) {
                errors.add("第 " + no + " 段为空");
                sumValid = false;
                continue;
            }
            if (Double.isNaN(seg.value) || Double.isInfinite(seg.value) || seg.value <= 0) {
                errors.add("第 " + no + " 段" + (p.targetType == TargetType.DISTANCE ? "距离" : "时长") + "需大于 0");
                sumValid = false;
            } else {
                if (p.targetType == TargetType.DISTANCE && seg.value < MIN_SEGMENT_DISTANCE_M) {
                    errors.add("第 " + no + " 段距离至少 100 米");
                } else if (p.targetType == TargetType.DISTANCE && seg.value > 100000) {
                    errors.add("第 " + no + " 段距离不能超过 100 公里");
                }
                if (p.targetType == TargetType.DURATION && seg.value < MIN_SEGMENT_DURATION_SEC) {
                    errors.add("第 " + no + " 段时长至少 30 秒");
                } else if (p.targetType == TargetType.DURATION && seg.value > 36000) {
                    errors.add("第 " + no + " 段时长不能超过 600 分钟");
                }
                sum += seg.value;
            }
            if (seg.paceSecPerKm != 0 && (seg.paceSecPerKm < RunConfig.PACE_MIN_SEC_PER_KM
                    || seg.paceSecPerKm > RunConfig.PACE_MAX_SEC_PER_KM)) {
                errors.add("第 " + no + " 段配速需在 2'30\"–15'00\"/公里之间");
            }
        }
        if (sumValid && Math.abs(sum - p.targetValue) > 1.0) {
            String unit = p.targetType == TargetType.DISTANCE
                    ? String.format(Locale.US, "%.2f 公里", p.targetValue / 1000.0)
                    : String.format(Locale.US, "%.0f 分钟", p.targetValue / 60.0);
            String sumText = p.targetType == TargetType.DISTANCE
                    ? String.format(Locale.US, "%.2f 公里", sum / 1000.0)
                    : String.format(Locale.US, "%.2f 分钟", sum / 60.0);
            errors.add("分段合计 " + sumText + "，与目标 " + unit + "不一致");
        }
        return errors;
    }

    public static boolean isValid(TrainingPlan p) {
        return validate(p).isEmpty();
    }

    /** True when any multi-segment plan has at least one pace target (pace judgment is active). */
    public static boolean hasPaceTargets(TrainingPlan p) {
        if (p == null) return false;
        for (var s : p.segments) if (s != null && s.paceSecPerKm > 0) return true;
        return false;
    }
}
