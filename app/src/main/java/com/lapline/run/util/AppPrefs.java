package com.lapline.run.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;

/** Local user preferences (SharedPreferences). */
public final class AppPrefs {
    public static final String TRANSITION_SLIDE = "slide";
    public static final String TRANSITION_FADE = "fade";
    public static final String TRANSITION_NONE = "none";

    private static final String FILE = "settings";

    private AppPrefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean ttsEnabled(Context c) {
        return sp(c).getBoolean("tts_enabled", true);
    }

    public static void setTtsEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("tts_enabled", v).apply();
    }

    public static boolean duckMusic(Context c) {
        return sp(c).getBoolean("duck_music", true);
    }

    public static void setDuckMusic(Context c, boolean v) {
        sp(c).edit().putBoolean("duck_music", v).apply();
    }

    public static boolean keepScreenOn(Context c) {
        return sp(c).getBoolean("keep_screen_on", true);
    }

    public static void setKeepScreenOn(Context c, boolean v) {
        sp(c).edit().putBoolean("keep_screen_on", v).apply();
    }

    public static double announceIntervalM(Context c) {
        String raw = sp(c).getString("announce_interval", "1000");
        try {
            double v = Double.parseDouble(raw == null ? "" : raw.trim());
            return (v >= 100 && v <= 5000) ? v : 1000.0;
        } catch (NumberFormatException e) {
            return 1000.0;
        }
    }

    public static void setAnnounceIntervalM(Context c, double meters) {
        double v = Math.max(100, Math.min(5000, meters));
        sp(c).edit().putString("announce_interval", String.valueOf(v)).apply();
    }

    private static final String KEY_COUNTDOWN = "countdown_thresholds";

    /** Enabled remaining-distance thresholds in metres, descending. Default: 500,400,300,200,100. */
    public static int[] countdownThresholdsM(Context c) {
        String raw = sp(c).getString(KEY_COUNTDOWN, "500,400,300,200,100");
        if (raw == null || raw.isEmpty()) return new int[0];
        String[] parts = raw.split(",");
        int[] vals = new int[parts.length];
        int n = 0;
        for (String p : parts) {
            try {
                int v = Integer.parseInt(p.trim());
                if (v > 0) vals[n++] = v;
            } catch (NumberFormatException ignored) { }
        }
        int[] out = java.util.Arrays.copyOf(vals, n);
        java.util.Arrays.sort(out);
        for (int i = 0, j = out.length - 1; i < j; i++, j--) {
            int t = out[i]; out[i] = out[j]; out[j] = t;
        }
        return out;
    }

    public static boolean countdownEnabled(Context c, int thresholdM) {
        for (int v : countdownThresholdsM(c)) if (v == thresholdM) return true;
        return false;
    }

    public static void setCountdownEnabled(Context c, int thresholdM, boolean enabled) {
        int[] current = countdownThresholdsM(c);
        java.util.TreeSet<Integer> set = new java.util.TreeSet<>();
        for (int v : current) set.add(v);
        if (enabled) set.add(thresholdM); else set.remove(thresholdM);
        StringBuilder sb = new StringBuilder();
        for (Integer v : set.descendingSet()) {
            if (sb.length() > 0) sb.append(",");
            sb.append(v);
        }
        sp(c).edit().putString(KEY_COUNTDOWN, sb.toString()).apply();
    }

    public static String transitionStyle(Context c) {
        return sp(c).getString("transition_style", TRANSITION_SLIDE);
    }

    public static void setTransitionStyle(Context c, String v) {
        sp(c).edit().putString("transition_style", v).apply();
    }

    /** Hard-coded in shared_prefs (user override), empty if not set. */
    public static String savedTencentKey(Context c) {
        return sp(c).getString("tencent_map_key", "");
    }

    public static void setSavedTencentKey(Context c, String v) {
        sp(c).edit().putString("tencent_map_key", v == null ? "" : v.trim()).apply();
    }

    /** Key injected from local.properties into the manifest meta-data, may be empty. */
    public static String defaultTencentKey(Context c) {
        try {
            ApplicationInfo ai = c.getPackageManager().getApplicationInfo(
                    c.getPackageName(), PackageManager.GET_META_DATA);
            Bundle b = ai.metaData;
            if (b != null) {
                Object v = b.get("TencentMapSDK");
                if (v instanceof String) return (String) v;
            }
        } catch (Exception ignored) { }
        return "";
    }

    /** Effective key: saved override if present, otherwise the build-time default. */
    public static String effectiveTencentKey(Context c) {
        String saved = savedTencentKey(c);
        return saved.isEmpty() ? defaultTencentKey(c) : saved;
    }

    // ---- AI fetched model list (last fetch, keyed by protocol + base URL so the dropdown works without re-fetching) ----

    private static final String KEY_AI_MODELS_SRC = "ai_model_list_source";
    private static final String KEY_AI_MODELS = "ai_model_list";

    public static void setAiModelList(Context c, String source, java.util.List<String> models) {
        StringBuilder sb = new StringBuilder();
        if (models != null) {
            for (String m : models) {
                if (m == null) continue;
                String t = m.trim();
                if (t.isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(t);
            }
        }
        sp(c).edit()
                .putString(KEY_AI_MODELS_SRC, source == null ? "" : source)
                .putString(KEY_AI_MODELS, sb.toString())
                .apply();
    }

    public static java.util.List<String> aiModelList(Context c, String source) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (source == null) return out;
        String src = sp(c).getString(KEY_AI_MODELS_SRC, "");
        if (!source.equals(src)) return out;
        String raw = sp(c).getString(KEY_AI_MODELS, "");
        if (raw == null) return out;
        for (String s : raw.split("\n")) {
            String t = s.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    // ---- AI plan assistant settings (stored locally only) ----

    public static String aiProtocol(Context c) {
        String v = sp(c).getString("ai_protocol", "openai");
        return "anthropic".equals(v) ? "anthropic" : "openai";
    }

    public static String aiBaseUrl(Context c) {
        String v = sp(c).getString("ai_base_url", "");
        if (v != null && !v.trim().isEmpty()) return v.trim();
        return aiProtocol(c).equals("anthropic")
                ? com.lapline.run.ai.AiSettings.DEFAULT_ANTHROPIC_URL
                : com.lapline.run.ai.AiSettings.DEFAULT_OPENAI_URL;
    }

    public static String aiApiKey(Context c) {
        return sp(c).getString("ai_api_key", "");
    }

    public static String aiModel(Context c) {
        String v = sp(c).getString("ai_model", "");
        if (v != null && !v.trim().isEmpty()) return v.trim();
        return aiProtocol(c).equals("anthropic")
                ? com.lapline.run.ai.AiSettings.DEFAULT_ANTHROPIC_MODEL
                : com.lapline.run.ai.AiSettings.DEFAULT_OPENAI_MODEL;
    }

    public static void setAiSettings(Context c, String protocol, String baseUrl, String apiKey, String model) {
        sp(c).edit()
                .putString("ai_protocol", protocol == null ? "openai" : protocol)
                .putString("ai_base_url", baseUrl == null ? "" : baseUrl.trim())
                .putString("ai_api_key", apiKey == null ? "" : apiKey.trim())
                .putString("ai_model", model == null ? "" : model.trim())
                .apply();
    }
}
