package com.lapline.run.ai;

import android.content.Context;

import com.lapline.run.util.AppPrefs;

/** User-configured AI provider settings: protocol, base URL, API key and model. */
public final class AiSettings {
    public static final String PROTOCOL_OPENAI = "openai";
    public static final String PROTOCOL_ANTHROPIC = "anthropic";
    public static final String DEFAULT_OPENAI_URL = "https://api.deepseek.com";
    public static final String DEFAULT_ANTHROPIC_URL = "https://api.anthropic.com";
    public static final String DEFAULT_OPENAI_MODEL = "deepseek-chat";
    public static final String DEFAULT_ANTHROPIC_MODEL = "claude-sonnet-4-5";

    public final String protocol;
    public final String baseUrl;
    public final String apiKey;
    public final String model;

    public AiSettings(String protocol, String baseUrl, String apiKey, String model) {
        this.protocol = PROTOCOL_ANTHROPIC.equals(protocol) ? PROTOCOL_ANTHROPIC : PROTOCOL_OPENAI;
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null ? "" : model.trim();
    }

    public boolean configured() {
        return !apiKey.isEmpty() && !baseUrl.isEmpty() && !model.isEmpty()
                && baseUrl.startsWith("https://");
    }

    public boolean isAnthropic() {
        return PROTOCOL_ANTHROPIC.equals(protocol);
    }

    public static AiSettings load(Context c) {
        return new AiSettings(
                AppPrefs.aiProtocol(c),
                AppPrefs.aiBaseUrl(c),
                AppPrefs.aiApiKey(c),
                AppPrefs.aiModel(c));
    }

    public void save(Context c) {
        AppPrefs.setAiSettings(c, protocol, baseUrl, apiKey, model);
    }

    /** Resolves the URL for a given endpoint, tolerating base URLs with or without trailing /v1. */
    public String endpoint(String endpoint) {
        String base = baseUrl;
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (isAnthropic()) {
            if (endpoint.equals("messages")) {
                if (base.endsWith("/messages")) return base;
                if (base.endsWith("/v1")) return base + "/messages";
                return base + "/v1/messages";
            }
            if (endpoint.equals("models")) {
                if (base.endsWith("/models")) return base;
                if (base.endsWith("/v1")) return base + "/models";
                return base + "/v1/models";
            }
        } else {
            if (endpoint.equals("chat")) {
                if (base.endsWith("/chat/completions")) return base;
                return base + "/chat/completions";
            }
            if (endpoint.equals("models")) {
                if (base.endsWith("/models")) return base;
                return base + "/models";
            }
        }
        return base;
    }
}
