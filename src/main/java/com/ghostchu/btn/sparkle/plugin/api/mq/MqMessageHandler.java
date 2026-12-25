package com.ghostchu.btn.sparkle.plugin.api.mq;

/**
 * Consumer callback for {@link MqMessage}. Throwing an exception instructs RocketMQ to
 * retry delivery later according to broker retry policy (and eventually route to DLQ).
 */
@FunctionalInterface
public interface MqMessageHandler {
    void onMessage(MqMessage message) throws Exception;
}
