package com.ghostchu.btn.sparkle.plugin.api.mq;

import org.jetbrains.annotations.Nullable;

/**
 * Plugin-scoped client for publishing and consuming non-blocking messages via Sparkle3's
 * Apache RocketMQ infrastructure (with transparent async local fallback when MQ is disabled).
 */
public interface PluginMqClient {
    boolean isRocketMqEnabled();

    /**
     * Builds a RocketMQ-safe topic name scoped to this plugin:
     * {@code <topicPrefix>plugin_<pluginId>_<suffix>}.
     */
    String pluginTopic(String suffix);

    /**
     * Builds a RocketMQ-safe consumer group name scoped to this plugin:
     * {@code <topicPrefix>plugin_<pluginId>_<suffix>}.
     */
    String pluginConsumerGroup(String suffix);

    void send(String topic, @Nullable String tag, @Nullable String key, byte[] body);

    void sendAsync(String topic, @Nullable String tag, @Nullable String key, byte[] body);

    void sendJson(String topic, @Nullable String tag, @Nullable String key, Object payload);

    void sendJsonAsync(String topic, @Nullable String tag, @Nullable String key, Object payload);

    MqSubscription subscribe(
            String topic,
            String consumerGroup,
            String tagExpression,
            int consumeThreadsMin,
            int consumeThreadsMax,
            MqMessageHandler handler
    );
}
