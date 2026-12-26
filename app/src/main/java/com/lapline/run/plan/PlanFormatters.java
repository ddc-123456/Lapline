package com.lapline.run.plan;

import com.lapline.run.engine.Formatters;
import com.lapline.run.engine.PlanSegment;
import com.lapline.run.engine.TargetType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Formatting helpers for plan values so pages do not scatter unit math. */
public final class PlanFormatters {
    private PlanFormatters() {}

    /** Target number for display: "10.00" km or "30" minutes. */
    public static String targetNumber(TrainingPlan p) {
        if (p.targetType == TargetType.DISTANCE) return Formatters.distanceKm(p.targetValue);
        return String.valueOf(Math.round(p.targetValue / 60.0));
    }

    public static String targetUnit(TrainingPlan p) {
        return p.targetType == TargetType.DISTANCE ? "公里" : "分钟";
    }

    public static String targetWithUnit(TrainingPlan p) {
        return targetNumber(p) + " " + targetUnit(p);
    }

    /** Segment value in display units: "5.00 公里" or "15 分钟". */
    public static String segmentValue(TrainingPlan p, PlanSegment seg) {
        if (p.targetType == TargetType.DISTANCE) return Formatters.distanceKm(seg.value) + " 公里";
        return Math.round(seg.value / 60.0) + " 分钟";
    }

    /** Compact segment value for list summaries: "5km", "1.5km", "400m" or "15 分". */
    public static String segmentCompact(TrainingPlan p, PlanSegment seg) {
        if (p.targetType == TargetType.DISTANCE) {
            if (seg.value < 1000) return Math.round(seg.value) + "m";
            double km = seg.value / 1000.0;
            double rounded = Math.round(km * 10.0) / 10.0;
            if (Math.abs(rounded - Math.round(rounded)) < 0.01) return String.format(Locale.US, "%.0fkm", rounded);
            return String.format(Locale.US, "%.1fkm", rounded);
        }
        return Math.round(seg.value / 60.0) + " 分";
    }

    public static String paceLabel(double paceSecPerKm) {
        if (paceSecPerKm <= 0) return "";
        return Formatters.pace(paceSecPerKm) + "/公里";
    }

    public static String paceShort(double paceSecPerKm) {
        return Formatters.pace(paceSecPerKm);
    }

    /** "3 段 · 5km @ 06'00" + 5km @ 07'00" + …" for list cards. */
    public static String segmentSummary(TrainingPlan p) {
        if (p == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(p.segments.size()).append(" 段 · ");
        if (p.segments.isEmpty()) return sb.toString();
        int shown = Math.min(3, p.segments.size());
        for (int i = 0; i < shown; i++) {
            PlanSegment s = p.segments.get(i);
            if (i > 0) sb.append(" + ");
            sb.append(segmentCompact(p, s));
            if (s.paceSecPerKm > 0) sb.append(" @ ").append(Formatters.pace(s.paceSecPerKm));
        }
        if (p.segments.size() > shown) sb.append(" + …");
        return sb.toString();
    }

    /** Preset announce intervals in metres: every 1 km, 500 m, 1/3 km, 200 m, 100 m. */
    public static final double[] INTERVAL_PRESETS = {1000.0, 500.0, 1000.0 / 3.0, 200.0, 100.0};

    /** Tolerance (metres) for treating a value as matching a preset / label bucket. */
    public static final double INTERVAL_EPS = 5.0;

    /** True when the value matches one of {@link #INTERVAL_PRESETS}. */
    public static boolean isPresetInterval(double intervalM) {
        for (double v : INTERVAL_PRESETS) {
            if (Math.abs(v - intervalM) < INTERVAL_EPS) return true;
        }
        return false;
    }

    /** True when two intervals render to the same label (e.g. 333 and 333.33 are both "每 1/3 公里"). */
    public static boolean sameInterval(double a, double b) {
        return intervalLabel(a).equals(intervalLabel(b));
    }

    public static String intervalLabel(double intervalM) {
        if (intervalM <= 0) return "每公里";
        if (Math.abs(intervalM - 1000) < INTERVAL_EPS) return "每公里";
        if (Math.abs(intervalM - 500) < INTERVAL_EPS) return "每半公里";
        if (Math.abs(intervalM - 1000.0 / 3.0) < INTERVAL_EPS) return "每 1/3 公里";
        if (intervalM >= 1000) {
            double rem = intervalM % 1000;
            if (rem < INTERVAL_EPS || 1000 - rem < INTERVAL_EPS) {
                return "每 " + Math.round(intervalM / 1000.0) + " 公里";
            }
        }
        return "每 " + Math.round(intervalM) + " 米";
    }

    public static String countdownLabel(int[] thresholds) {
        if (thresholds == null || thresholds.length == 0) return "全部关闭";
        List<Integer> list = new ArrayList<>();
        for (int v : thresholds) list.add(v);
        java.util.Collections.sort(list, java.util.Collections.reverseOrder());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(" / ");
            sb.append(list.get(i));
        }
        return sb.toString() + " 米";
    }

    /** Estimated total time in ms if every segment has a target pace; -1 otherwise. */
    public static long estimatedDurationMs(TrainingPlan p) {
        if (p == null || p.segments.isEmpty()) return -1;
        double total = 0;
        for (PlanSegment s : p.segments) {
            if (s.paceSecPerKm <= 0) return -1;
            if (p.targetType == TargetType.DISTANCE) {
                total += (s.value / 1000.0) * s.paceSecPerKm;
            } else {
                total += s.value;
            }
        }
        return Math.round(total * 1000.0);
    }

    /** Estimated distance for a duration plan when every segment has a pace; -1 otherwise. */
    public static double estimatedDistanceM(TrainingPlan p) {
        if (p == null || p.targetType != TargetType.DURATION || p.segments.isEmpty()) return -1;
        double total = 0;
        for (PlanSegment s : p.segments) {
            if (s.paceSecPerKm <= 0) return -1;
            total += (s.value / s.paceSecPerKm) * 1000.0;
        }
        return total;
    }

    /** Per-segment estimate label: "≈ 30:00" (distance) or "≈ 5.00 公里" (duration); empty when unknown. */
    public static String segmentEstimate(TrainingPlan p, PlanSegment s) {
        if (s.paceSecPerKm <= 0) return "";
        if (p.targetType == TargetType.DISTANCE) {
            long ms = Math.round((s.value / 1000.0) * s.paceSecPerKm * 1000.0);
            return "≈ " + Formatters.duration(ms);
        }
        double meters = (s.value / s.paceSecPerKm) * 1000.0;
        return "≈ " + Formatters.distanceKm(meters) + " 公里";
    }

    public static String segmentValuePlain(TrainingPlan p, double value) {
        if (p.targetType == TargetType.DISTANCE) return Formatters.distanceKm(value) + " 公里";
        return Math.round(value / 60.0) + " 分钟";
    }
}
