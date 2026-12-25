package com.lapline.run.plan;

import com.lapline.run.engine.RunConfig;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses the JSON returned by an AI provider (already reduced to the JSON object text)
 * and serializes a {@link TrainingPlan} back to the canonical JSON format.
 *
 * Canonical schema (version 1):
 * {"version":1,"name":"10公里渐进跑","goal":{"type":"distance|duration","valueM":10000},
 *  "segments":[{"distanceM":5000,"paceSecPerKm":360}],
 *  "announce":{"intervalM":1000,"countdownM":[500,400,300,200,100]},
 *  "clarification":null}
 * For duration plans segments use "durationS" instead of "distanceM" and goal uses "valueS".
 */
public final class PlanJson {
    public static final int VERSION = 1;

    /** Thrown when the text cannot be read as a plan object at all. */
    public static final class ParseException extends Exception {
        public ParseException(String message) { super(message); }
    }

    private PlanJson() {}

    /**
     * Tolerantly extracts the first JSON object from model text: strips markdown fences and
     * leading/trailing prose. Returns null when no balanced object is found.
     */
    public static String extractJsonObject(String raw) {
        if (raw == null) return null;
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstNl = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNl > 0 && lastFence > firstNl) text = text.substring(firstNl + 1, lastFence).trim();
        }
        int start = text.indexOf('{');
        if (start < 0) return null;
        int depth = 0;
        boolean inString = false;
        boolean escape = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == '"') inString = false;
                continue;
            }
            if (c == '"') inString = true;
            else if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return text.substring(start, i + 1);
            }
        }
        return null;
    }

    public static TrainingPlan parse(String raw) throws ParseException {
        String json = extractJsonObject(raw);
        if (json == null) throw new ParseException("AI 返回的内容里没有找到 JSON");
        try {
            return fromJson(new JSONObject(json));
        } catch (JSONException e) {
            throw new ParseException("AI 返回的 JSON 无法解析：" + e.getMessage());
        }
    }

    public static TrainingPlan fromJson(JSONObject o) throws JSONException {
        TrainingPlan p = new TrainingPlan();
        p.clarification = optNullableString(o, "clarification");
        if (p.clarification != null && !p.clarification.trim().isEmpty()) {
            p.clarification = p.clarification.trim();
            p.name = optString(o, "name", "");
            return p;
        }
        p.name = optString(o, "name", "").trim();

        JSONObject goal = o.optJSONObject("goal");
        if (goal == null) throw new JSONException("缺少 goal");
        String type = optString(goal, "type", "distance").trim().toLowerCase(Locale.ROOT);
        if ("duration".equals(type) || "time".equals(type)) {
            p.targetType = com.lapline.run.engine.TargetType.DURATION;
            double sec = goal.has("valueS") ? goal.optDouble("valueS", 0)
                    : goal.optDouble("valueMin", 0) * 60.0;
            p.targetValue = sec;
        } else {
            p.targetType = com.lapline.run.engine.TargetType.DISTANCE;
            double m = goal.has("valueM") ? goal.optDouble("valueM", 0)
                    : goal.has("valueKm") ? goal.optDouble("valueKm", 0) * 1000.0 : 0;
            p.targetValue = m;
        }

        JSONArray segs = o.optJSONArray("segments");
        if (segs != null) {
            for (int i = 0; i < segs.length(); i++) {
                JSONObject s = segs.optJSONObject(i);
                if (s == null) continue;
                double value;
                if (p.targetType == com.lapline.run.engine.TargetType.DISTANCE) {
                    value = s.has("distanceM") ? s.optDouble("distanceM", 0)
                            : s.has("distanceKm") ? s.optDouble("distanceKm", 0) * 1000.0
                            : s.optDouble("value", 0);
                } else {
                    value = s.has("durationS") ? s.optDouble("durationS", 0)
                            : s.has("durationMin") ? s.optDouble("durationMin", 0) * 60.0
                            : s.optDouble("value", 0);
                }
                double pace = s.optDouble("paceSecPerKm", 0);
                if (Double.isNaN(pace) || pace < 0) pace = 0;
                p.segments.add(new com.lapline.run.engine.PlanSegment(value, pace));
            }
        }

        JSONObject ann = o.optJSONObject("announce");
        if (ann != null) {
            if (ann.has("intervalM")) {
                double iv = ann.optDouble("intervalM", 1000);
                if (!Double.isNaN(iv) && iv >= 100 && iv <= 5000) p.announceIntervalM = iv;
            }
            JSONArray cd = ann.optJSONArray("countdownM");
            if (cd != null) {
                List<Integer> vals = new ArrayList<>();
                for (int i = 0; i < cd.length(); i++) {
                    int v = cd.optInt(i, -1);
                    if (v > 0) vals.add(v);
                }
                int[] arr = new int[vals.size()];
                for (int i = 0; i < arr.length; i++) arr[i] = vals.get(i);
                p.countdownThresholdsM = arr;
            }
        }
        p.rawJson = toJson(p).toString();
        return p;
    }

    public static JSONObject toJson(TrainingPlan p) {
        JSONObject o = new JSONObject();
        try {
            o.put("version", VERSION);
            o.put("name", p.name == null ? "" : p.name);
            JSONObject goal = new JSONObject();
            if (p.targetType == com.lapline.run.engine.TargetType.DURATION) {
                goal.put("type", "duration");
                goal.put("valueS", round(p.targetValue));
            } else {
                goal.put("type", "distance");
                goal.put("valueM", round(p.targetValue));
            }
            o.put("goal", goal);
            JSONArray segs = new JSONArray();
            for (var seg : p.segments) {
                JSONObject s = new JSONObject();
                if (p.targetType == com.lapline.run.engine.TargetType.DURATION) {
                    s.put("durationS", round(seg.value));
                } else {
                    s.put("distanceM", round(seg.value));
                }
                s.put("paceSecPerKm", round(seg.paceSecPerKm));
                segs.put(s);
            }
            o.put("segments", segs);
            JSONObject ann = new JSONObject();
            ann.put("intervalM", round(p.announceIntervalM));
            JSONArray cd = new JSONArray();
            if (p.countdownThresholdsM != null) {
                for (int v : p.countdownThresholdsM) cd.put(v);
            }
            ann.put("countdownM", cd);
            o.put("announce", ann);
            if (p.clarification != null) o.put("clarification", p.clarification);
        } catch (JSONException ignored) { }
        return o;
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static String optString(JSONObject o, String key, String def) {
        Object v = o.opt(key);
        return v instanceof String ? (String) v : def;
    }

    private static String optNullableString(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) return null;
        return v instanceof String ? (String) v : null;
    }
}
