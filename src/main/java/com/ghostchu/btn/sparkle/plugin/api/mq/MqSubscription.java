package com.ghostchu.btn.sparkle.plugin.api.mq;

/**
 * Handle to an active RocketMQ push consumer subscription (or local fallback listener).
 */
public interface MqSubscription extends AutoCloseable {
    String getTopic();

    String getConsumerGroup();

    boolean isActive();

    @Override
    void close();
}
