package com.lapline.run.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** System and user prompts that turn free-form Chinese descriptions into the plan JSON schema. */
public final class PlanPrompts {
    private PlanPrompts() {}

    public static final String SYSTEM_PROMPT =
            "你是一个跑步训练计划生成助手。用户会用自然语言描述一次跑步的目标与分段安排，"
                    + "你必须只输出一个 JSON 对象，不要输出任何解释、Markdown 或代码块标记。\n"
                    + "JSON 格式（version=1）：\n"
                    + "{\n"
                    + "  \"version\": 1,\n"
                    + "  \"name\": \"计划名称，简短中文\",\n"
                    + "  \"goal\": { \"type\": \"distance\" 或 \"duration\", \"valueM\": 距离目标米数, \"valueS\": 时长目标秒数 },\n"
                    + "  \"segments\": [ { \"distanceM\": 分段距离米, \"durationS\": 分段时长秒, \"paceSecPerKm\": 目标配速秒每公里(0表示不设) } ],\n"
                    + "  \"announce\": { \"intervalM\": 1000, \"countdownM\": [500,400,300,200,100] },\n"
                    + "  \"clarification\": null\n"
                    + "}\n"
                    + "规则：\n"
                    + "1. 只支持一个总目标：距离（goal.type=distance，valueM 为米）或时长（goal.type=duration，valueS 为秒）。\n"
                    + "2. 距离目标的 segments 每段只用 distanceM；时长目标的 segments 每段只用 durationS；不要混用，也不要同时给两种字段。\n"
                    + "3. 所有分段之和必须严格等于总目标。\n"
                    + "4. 配速用秒每公里，范围 150–900（2分30秒–15分每公里）；用户没提配速就填 0。\n"
                    + "5. 距离范围 500–100000 米，时长范围 300–36000 秒，分段 1–20 段，每段至少 100 米或 30 秒。\n"
                    + "6. 播报间隔 intervalM 是 100–5000 之间的整数（单位米）：每公里=1000，每半公里=500，每 1/3 公里=333，每 200 米=200，每 100 米=100。用户说“每 X 公里/米”就换算成米（如“每 1/3 公里”=333）；用户没提就用 1000。\n"
                    + "7. countdownM 默认 [500,400,300,200,100]；用户特别要求才调整。\n"
                    + "8. 如果用户描述缺少关键信息（比如没说要跑多久/多远、或者分段加起来和目标不一致又无法推断），"
                    + "不要猜测，返回 {\"clarification\":\"用一句中文说明需要用户补充什么\"}，其他字段可省略。\n"
                    + "9. 用户若说“跑 10 公里，前 5 公里配速 6 分钟，后 5 公里配速 7 分钟”，应输出 2 段："
                    + "distanceM 5000 paceSecPerKm 360，distanceM 5000 paceSecPerKm 420，goal.valueM 10000。";

    public static String userMessage(String description, String feedback) {
        StringBuilder sb = new StringBuilder();
        sb.append("请把下面的跑步想法整理成计划 JSON：\n").append(description == null ? "" : description.trim());
        if (feedback != null && !feedback.trim().isEmpty()) {
            sb.append("\n\n用户对上一版计划提出的修改意见（请据此重新生成，并仍然只输出 JSON）：\n")
                    .append(feedback.trim());
        }
        return sb.toString();
    }

    /** Spoken/plain-text summary used in the preview screen title and lists. */
    public static String segmentSummary(com.lapline.run.plan.TrainingPlan p) {
        if (p == null || p.segments.isEmpty()) return "";
        List<String> parts = new ArrayList<>();
        for (var seg : p.segments) {
            String amount;
            if (p.targetType == com.lapline.run.engine.TargetType.DISTANCE) {
                double km = seg.value / 1000.0;
                amount = String.format(Locale.US, (Math.abs(km - Math.round(km)) < 0.005) ? "%.0fkm" : "%.2fkm", km);
            } else {
                double min = seg.value / 60.0;
                amount = String.format(Locale.US, (Math.abs(min - Math.round(min)) < 0.05) ? "%.0f分钟" : "%.1f分钟", min);
            }
            if (seg.paceSecPerKm > 0) {
                amount += " @" + com.lapline.run.engine.Formatters.pace(seg.paceSecPerKm);
            }
            parts.add(amount);
        }
        return android.text.TextUtils.join(" + ", parts);
    }
}
