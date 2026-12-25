package com.ghostchu.btn.sparkle.plugin.runtime;

import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessageHandler;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqSubscription;
import com.ghostchu.btn.sparkle.plugin.api.mq.PluginMqClient;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class DefaultPluginMqClient implements PluginMqClient {
    private final String pluginId;
    private final ClassLoader pluginClassLoader;
    private final SparkleMqService mqService;
    private final CopyOnWriteArrayList<MqSubscription> ownedSubscriptions = new CopyOnWriteArrayList<>();

    public DefaultPluginMqClient(String pluginId, ClassLoader pluginClassLoader, SparkleMqService mqService) {
        this.pluginId = pluginId;
        this.pluginClassLoader = pluginClassLoader;
        this.mqService = mqService;
    }

    @Override
    public boolean isRocketMqEnabled() {
        return mqService.isRocketMqEnabled();
    }

    @Override
    public String pluginTopic(String suffix) {
        return mqService.pluginTopic(pluginId, suffix);
    }

    @Override
    public String pluginConsumerGroup(String suffix) {
        return mqService.pluginConsumerGroup(pluginId, suffix);
    }

    @Override
    public void send(String topic, @Nullable String tag, @Nullable String key, byte[] body) {
        mqService.send(topic, tag, key, body);
    }

    @Override
    public void sendAsync(String topic, @Nullable String tag, @Nullable String key, byte[] body) {
        mqService.sendAsync(topic, tag, key, body);
    }

    @Override
    public void sendJson(String topic, @Nullable String tag, @Nullable String key, Object payload) {
        mqService.sendJson(topic, tag, key, payload);
    }

    @Override
    public void sendJsonAsync(String topic, @Nullable String tag, @Nullable String key, Object payload) {
        mqService.sendJsonAsync(topic, tag, key, payload);
    }

    @Override
    public MqSubscription subscribe(
            String topic,
            String consumerGroup,
            String tagExpression,
            int consumeThreadsMin,
            int consumeThreadsMax,
            MqMessageHandler handler
    ) {
        MqMessageHandler wrapped = message -> {
            ClassLoader prev = Thread.currentThread().getContextClassLoader();
            Thread.currentThread().setContextClassLoader(pluginClassLoader);
            try {
                handler.onMessage(message);
            } finally {
                Thread.currentThread().setContextClassLoader(prev);
            }
        };
        MqSubscription sub = mqService.subscribe(
                topic, consumerGroup, tagExpression, consumeThreadsMin, consumeThreadsMax, wrapped
        );
        ownedSubscriptions.add(sub);
        return sub;
    }

    public void closeAllSubscriptions() {
        for (MqSubscription sub : List.copyOf(ownedSubscriptions)) {
            try {
                sub.close();
            } catch (Exception ignored) {
            }
        }
        ownedSubscriptions.clear();
    }
}
