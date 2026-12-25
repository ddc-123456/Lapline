package com.lapline.run.ai;

import com.lapline.run.R;

/** Maps an AI error message/kind to the shared error card's title, detail and "go to settings" visibility. */
public final class AiErrorUi {
    private AiErrorUi() {}

    public static final class Info {
        public final String title;
        public final String detail;
        public final boolean showSettings;

        Info(String title, String detail, boolean showSettings) {
            this.title = title;
            this.detail = detail;
            this.showSettings = showSettings;
        }
    }

    /**
     * Kind strings emitted by AiClient; raw messages are also accepted because callbacks only
     * carry the message text. Checks are ordered from most specific to most general.
     */
    public static Info info(String kind, String message) {
        String k = kind == null ? "" : kind;
        String msg = message == null ? "" : message;
        if (k.contains("auth") || msg.contains("API Key") || msg.contains("401") || msg.contains("403")) {
            return new Info("API Key 无效或已过期", "请到 AI 设置页检查 Key 是否正确", true);
        }
        if (k.contains("rate") || k.contains("rate_limit") || msg.contains("429") || msg.contains("频繁")
                || msg.contains("额度不足")) {
            return new Info("请求太频繁，被限流了", "稍等一会再试，或换一个模型", false);
        }
        if (k.contains("timeout") || msg.contains("超时")) {
            return new Info("请求超时", "网络较慢或服务没有响应，请稍后重试", false);
        }
        if (k.contains("not_found") || msg.contains("404") || msg.contains("接口地址") || msg.contains("不支持拉取模型")) {
            return new Info("服务地址或模型不存在", "请检查 AI 设置里的服务地址和模型名", true);
        }
        if (k.contains("network") || msg.contains("网络")) {
            return new Info("网络连接失败", "请检查网络后重试", false);
        }
        if (k.contains("parse") || msg.contains("无法解析") || msg.contains("没有找到 JSON")
                || msg.contains("缺少 goal") || msg.contains("返回内容为空")) {
            return new Info("AI 返回的内容无法解析为计划", "可以换个说法，或让 AI 重新生成", false);
        }
        if (msg.contains("暂时不可用") || msg.contains("不可用") || msg.contains("500") || msg.contains("502")
                || msg.contains("503")) {
            return new Info("AI 服务暂时不可用", "服务商返回错误，稍后再试", false);
        }
        if (k.contains("bad_request") || msg.contains("请求被拒绝") || msg.contains("拉取模型被拒绝")) {
            return new Info("请求被 AI 服务拒绝", "请检查服务地址、模型名和请求内容后重试", false);
        }
        if (msg.contains("请先填写") || msg.contains("请先选择") || msg.contains("尚未配置")
                || msg.contains("请先完整填写") || msg.contains("必须以 https")) {
            return new Info("AI 配置不完整", "请到 AI 设置页填写服务地址、Key 和模型", true);
        }
        return new Info("生成失败", "未知错误，请重试", false);
    }

    public static Info configMissing() {
        return new Info("AI 配置不完整", "请到 AI 设置页填写服务地址、Key 和模型", true);
    }
}
