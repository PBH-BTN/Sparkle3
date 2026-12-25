package com.ghostchu.btn.sparkle.plugin.api.mq;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;

/**
 * Immutable message delivered from Apache RocketMQ (or local async fallback when MQ is disabled).
 */
public record MqMessage(
        String topic,
        @Nullable String tag,
        @Nullable String key,
        @Nullable String msgId,
        byte[] body,
        int reconsumeTimes
) {
    public String bodyAsString() {
        return body == null || body.length == 0 ? "" : new String(body, StandardCharsets.UTF_8);
    }
}
