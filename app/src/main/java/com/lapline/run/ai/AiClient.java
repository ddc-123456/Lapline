package com.lapline.run.ai;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal AI provider client using HttpURLConnection + org.json (no extra dependencies).
 * Supports two protocols: OpenAI-compatible chat/completions and Anthropic messages.
 * All callbacks are delivered on the main thread.
 */
public final class AiClient {
    public interface Callback<T> {
        void onSuccess(T value);
        void onError(String message);
    }

    /** Error with a user-facing Chinese message and a machine-readable kind. */
    public static final class AiException extends Exception {
        public final String kind;

        public AiException(String kind, String message) {
            super(message);
            this.kind = kind;
        }
    }

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 60000;

    private AiClient() {}

    /** Builds a plan generation prompt and returns the assistant's raw text. */
    public static Cancelable generatePlan(AiSettings settings, String description, String feedback, Callback<String> cb) {
        String system = PlanPrompts.SYSTEM_PROMPT;
        String user = PlanPrompts.userMessage(description, feedback);
        return chat(settings, system, user, true, cb);
    }

    /** Fetches available model ids from the provider's /models endpoint. */
    public static Cancelable listModels(AiSettings settings, Callback<List<String>> cb) {
        Cancelable c = new Cancelable();
        if (settings == null || settings.apiKey.isEmpty()) {
            MAIN.post(() -> cb.onError("请先填写 AI 服务商的 API Key"));
            return c;
        }
        if (!settings.baseUrl.startsWith("https://")) {
            MAIN.post(() -> cb.onError("服务地址必须以 https:// 开头"));
            return c;
        }
        EXECUTOR.execute(() -> {
            try {
                List<String> models = fetchModels(settings, c);
                if (c.isCancelled()) return;
                MAIN.post(() -> cb.onSuccess(models));
            } catch (AiException e) {
                if (c.isCancelled()) return;
                MAIN.post(() -> cb.onError(e.getMessage()));
            } catch (Exception e) {
                if (c.isCancelled()) return;
                MAIN.post(() -> cb.onError("网络请求失败：" + e.getMessage()));
            }
        });
        return c;
    }

    /** Sends a tiny request to verify the key, endpoint and model work. */
    public static Cancelable testConnection(AiSettings settings, Callback<String> cb) {
        if (settings == null || !settings.configured()) {
            MAIN.post(() -> cb.onError("请先完整填写协议、服务地址、API Key 和模型"));
            return new Cancelable();
        }
        return chat(settings, "你只需要回复两个字的确认。", "请回复：连接成功", false, new Callback<String>() {
            @Override
            public void onSuccess(String value) {
                cb.onSuccess("连接成功");
            }

            @Override
            public void onError(String message) {
                cb.onError(message);
            }
        });
    }

    public static final class Cancelable {
        private volatile HttpURLConnection connection;
        private volatile boolean cancelled;

        public void cancel() {
            cancelled = true;
            HttpURLConnection c = connection;
            if (c != null) {
                try { c.disconnect(); } catch (Exception ignored) { }
            }
        }

        public boolean isCancelled() {
            return cancelled;
        }

        void attach(HttpURLConnection c) {
            this.connection = c;
            if (cancelled) {
                try { c.disconnect(); } catch (Exception ignored) { }
            }
        }
    }

    private static Cancelable chat(AiSettings settings, String system, String user,
                                   boolean jsonMode, Callback<String> cb) {
        Cancelable c = new Cancelable();
        if (settings == null || settings.apiKey.isEmpty()) {
            MAIN.post(() -> cb.onError("尚未配置 AI 服务商，请先到 设置 › AI 计划助手 填写 API Key"));
            return c;
        }
        if (!settings.baseUrl.startsWith("https://")) {
            MAIN.post(() -> cb.onError("服务地址必须以 https:// 开头"));
            return c;
        }
        if (settings.model.isEmpty()) {
            MAIN.post(() -> cb.onError("请先选择或填写模型名称"));
            return c;
        }
        EXECUTOR.execute(() -> {
            try {
                String text = settings.isAnthropic()
                        ? anthropicChat(settings, system, user, c)
                        : openAiChat(settings, system, user, jsonMode, c);
                if (c.isCancelled()) return;
                MAIN.post(() -> cb.onSuccess(text));
            } catch (AiException e) {
                if (!c.isCancelled()) MAIN.post(() -> cb.onError(e.getMessage()));
            } catch (Exception e) {
                if (!c.isCancelled()) MAIN.post(() -> cb.onError("网络请求失败：" + e.getMessage()));
            }
        });
        return c;
    }

    private static String openAiChat(AiSettings s, String system, String user, boolean jsonMode,
                                     Cancelable cancel) throws AiException {
        String url = s.endpoint("chat");
        try {
            return openAiOnce(s, system, user, url, jsonMode, cancel);
        } catch (AiException e) {
            // Some OpenAI-compatible providers reject response_format; retry once without it.
            if (jsonMode && "bad_request".equals(e.kind)) {
                return openAiOnce(s, system, user, url, false, cancel);
            }
            throw e;
        }
    }

    private static String openAiOnce(AiSettings s, String system, String user, String url,
                                     boolean jsonMode, Cancelable cancel) throws AiException {
        JSONObject body = new JSONObject();
        try {
            body.put("model", s.model);
            JSONArray messages = new JSONArray();
            JSONObject sys = new JSONObject();
            sys.put("role", "system");
            sys.put("content", system);
            messages.put(sys);
            JSONObject usr = new JSONObject();
            usr.put("role", "user");
            usr.put("content", user);
            messages.put(usr);
            body.put("messages", messages);
            body.put("temperature", 0.2);
            body.put("max_tokens", 2048);
            if (jsonMode) {
                JSONObject rf = new JSONObject();
                rf.put("type", "json_object");
                body.put("response_format", rf);
            }
        } catch (JSONException e) {
            throw new AiException("bad_request", "请求构造失败");
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            cancel.attach(conn);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + s.apiKey);
            conn.setDoOutput(true);
            writeBody(conn, body.toString());
            int code = conn.getResponseCode();
            String resp = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code == 401 || code == 403) throw new AiException("auth", "API Key 无效或没有权限（" + code + "）");
            if (code == 404) throw new AiException("not_found", "接口地址或模型不存在（404），请检查服务地址和模型名");
            if (code == 429) throw new AiException("rate_limit", "请求过于频繁或额度不足（429），请稍后再试");
            if (code >= 400 && code < 500) throw new AiException("bad_request", "请求被拒绝（" + code + "）：" + shortError(resp));
            if (code >= 500) throw new AiException("server", "AI 服务商暂时不可用（" + code + "），请稍后重试");
            JSONObject o = new JSONObject(resp);
            JSONArray choices = o.optJSONArray("choices");
            if (choices == null || choices.length() == 0) throw new AiException("bad_response", "AI 返回内容为空");
            JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
            String content = msg == null ? null : msg.optString("content", "");
            if (content == null || content.trim().isEmpty()) throw new AiException("bad_response", "AI 返回内容为空");
            return content;
        } catch (AiException e) {
            if (cancel.isCancelled()) throw new AiException("cancelled", "已取消");
            throw e;
        } catch (java.net.SocketTimeoutException e) {
            throw new AiException("timeout", "请求超时，请检查网络后重试");
        } catch (IOException e) {
            throw new AiException("network", "网络连接失败：" + e.getMessage());
        } catch (JSONException e) {
            throw new AiException("bad_response", "AI 返回的内容无法解析");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String anthropicChat(AiSettings s, String system, String user, Cancelable cancel)
            throws AiException {
        String url = s.endpoint("messages");
        JSONObject body = new JSONObject();
        try {
            body.put("model", s.model);
            body.put("max_tokens", 2048);
            body.put("system", system);
            JSONArray messages = new JSONArray();
            JSONObject usr = new JSONObject();
            usr.put("role", "user");
            usr.put("content", user);
            messages.put(usr);
            body.put("messages", messages);
        } catch (JSONException e) {
            throw new AiException("bad_request", "请求构造失败");
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            cancel.attach(conn);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("x-api-key", s.apiKey);
            conn.setRequestProperty("anthropic-version", "2023-06-01");
            conn.setDoOutput(true);
            writeBody(conn, body.toString());
            int code = conn.getResponseCode();
            String resp = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code == 401 || code == 403) throw new AiException("auth", "API Key 无效或没有权限（" + code + "）");
            if (code == 404) throw new AiException("not_found", "接口地址或模型不存在（404），请检查服务地址和模型名");
            if (code == 429) throw new AiException("rate_limit", "请求过于频繁或额度不足（429），请稍后再试");
            if (code >= 400 && code < 500) throw new AiException("bad_request", "请求被拒绝（" + code + "）：" + shortError(resp));
            if (code >= 500) throw new AiException("server", "AI 服务商暂时不可用（" + code + "），请稍后重试");
            JSONObject o = new JSONObject(resp);
            JSONArray content = o.optJSONArray("content");
            StringBuilder sb = new StringBuilder();
            if (content != null) {
                for (int i = 0; i < content.length(); i++) {
                    JSONObject part = content.optJSONObject(i);
                    if (part != null && "text".equals(part.optString("type"))) sb.append(part.optString("text", ""));
                }
            }
            if (sb.length() == 0) throw new AiException("bad_response", "AI 返回内容为空");
            return sb.toString();
        } catch (AiException e) {
            if (cancel.isCancelled()) throw new AiException("cancelled", "已取消");
            throw e;
        } catch (java.net.SocketTimeoutException e) {
            throw new AiException("timeout", "请求超时，请检查网络后重试");
        } catch (IOException e) {
            throw new AiException("network", "网络连接失败：" + e.getMessage());
        } catch (JSONException e) {
            throw new AiException("bad_response", "AI 返回的内容无法解析");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static List<String> fetchModels(AiSettings s, Cancelable cancel) throws AiException {
        String url = s.endpoint("models");
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            cancel.attach(conn);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(30000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "application/json");
            if (s.isAnthropic()) {
                conn.setRequestProperty("x-api-key", s.apiKey);
                conn.setRequestProperty("anthropic-version", "2023-06-01");
            } else {
                conn.setRequestProperty("Authorization", "Bearer " + s.apiKey);
            }
            int code = conn.getResponseCode();
            String resp = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            if (code == 401 || code == 403) throw new AiException("auth", "API Key 无效或没有权限（" + code + "）");
            if (code == 404) throw new AiException("not_found", "该服务商不支持拉取模型列表（404），请手动填写模型名");
            if (code == 429) throw new AiException("rate_limit", "请求过于频繁（429），请稍后再试");
            if (code >= 400 && code < 500) throw new AiException("bad_request", "拉取模型被拒绝（" + code + "）：" + shortError(resp));
            if (code >= 500) throw new AiException("server", "服务商暂时不可用（" + code + "）");
            JSONObject o = new JSONObject(resp);
            JSONArray data = o.optJSONArray("data");
            List<String> out = new ArrayList<>();
            if (data != null) {
                for (int i = 0; i < data.length(); i++) {
                    JSONObject m = data.optJSONObject(i);
                    if (m == null) continue;
                    String id = m.optString("id", "");
                    if (id.isEmpty()) id = m.optString("name", "");
                    if (!id.isEmpty()) out.add(id);
                }
            }
            // Anthropic returns newest first; keep provider order, OpenAI often returns alphabetical.
            if (!s.isAnthropic()) Collections.sort(out);
            return out;
        } catch (AiException e) {
            if (cancel.isCancelled()) throw new AiException("cancelled", "已取消");
            throw e;
        } catch (java.net.SocketTimeoutException e) {
            throw new AiException("timeout", "请求超时，请检查网络后重试");
        } catch (IOException e) {
            throw new AiException("network", "网络连接失败：" + e.getMessage());
        } catch (JSONException e) {
            throw new AiException("bad_response", "模型列表无法解析");
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void writeBody(HttpURLConnection conn, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        conn.setFixedLengthStreamingMode(bytes.length);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(bytes);
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            return sb.toString();
        }
    }

    private static String shortError(String resp) {
        if (resp == null || resp.trim().isEmpty()) return "无详细信息";
        String s = resp.trim();
        try {
            JSONObject o = new JSONObject(s);
            JSONObject err = o.optJSONObject("error");
            if (err != null) {
                String msg = err.optString("message", "");
                if (!msg.isEmpty()) return msg.length() > 120 ? msg.substring(0, 120) + "…" : msg;
            }
            String msg = o.optString("message", "");
            if (!msg.isEmpty()) return msg;
        } catch (Exception ignored) { }
        return s.length() > 120 ? s.substring(0, 120) + "…" : s;
    }
}
