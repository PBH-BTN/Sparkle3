package com.ghostchu.btn.sparkle.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessageHandler;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqSubscription;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.common.consumer.ConsumeFromWhere;
import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.common.topic.TopicValidator;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Unified Apache RocketMQ 5.x (remoting protocol) messaging facade for both Sparkle3 core
 * pipelines and external JAR plugins.
 *
 * <p>When {@code sparkle.rocketmq.enabled=true}, messages are published via a shared
 * {@link DefaultMQProducer} and consumed concurrently via {@link DefaultMQPushConsumer}s with
 * automatic broker retry and DLQ. When disabled, registered subscribers receive messages
 * asynchronously on virtual threads so tests and MQ-free deployments keep working seamlessly.
 */
@Service
@Slf4j
public class SparkleMqService {
    private final RocketMqProperties properties;
    private final ObjectMapper objectMapper;

    private volatile @Nullable DefaultMQProducer producer;
    private final AtomicBoolean rocketMqStarted = new AtomicBoolean(false);
    private final CopyOnWriteArrayList<MqSubscription> activeSubscriptions = new CopyOnWriteArrayList<>();
    private final Map<String, CopyOnWriteArrayList<LocalSubscription>> localSubscribers = new ConcurrentHashMap<>();
    private final Set<String> ensuredTopics = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> lastCreateAttemptMs = new ConcurrentHashMap<>();
    private final Map<String, Long> lastWarnLogMs = new ConcurrentHashMap<>();
    private static final long CREATE_RETRY_INTERVAL_MS = 15_000L;
    private static final long WARN_LOG_INTERVAL_MS = 10_000L;
    private static final int DEFAULT_TOPIC_QUEUES = 4;

    public SparkleMqService(RocketMqProperties properties) {
        this.properties = properties;
        this.objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @PostConstruct
    public synchronized void start() {
        if (!properties.isEnabled()) {
            log.info("Apache RocketMQ integration is disabled (sparkle.rocketmq.enabled=false); using local async fallback.");
            return;
        }
        try {
            DefaultMQProducer mqProducer = new DefaultMQProducer(sanitizeIdentifier(properties.getProducerGroup()));
            mqProducer.setNamesrvAddr(properties.getNamesrvAddr());
            mqProducer.setSendMsgTimeout(Math.max(500, properties.getSendTimeoutMs()));
            mqProducer.setRetryTimesWhenSendFailed(Math.max(0, properties.getRetryTimesWhenSendFailed()));
            mqProducer.setRetryTimesWhenSendAsyncFailed(Math.max(0, properties.getRetryTimesWhenSendFailed()));
            mqProducer.start();
            this.producer = mqProducer;
            this.rocketMqStarted.set(true);
            log.info("Connected Apache RocketMQ producer '{}' to NameServer {}",
                    mqProducer.getProducerGroup(), properties.getNamesrvAddr());
        } catch (Exception e) {
            log.error("Failed to start Apache RocketMQ producer for NameServer {}: {}",
                    properties.getNamesrvAddr(), e.getMessage(), e);
            throw new IllegalStateException("Failed to initialize Apache RocketMQ producer", e);
        }
    }

    @PreDestroy
    public synchronized void shutdown() {
        for (MqSubscription sub : List.copyOf(activeSubscriptions)) {
            try {
                sub.close();
            } catch (Exception e) {
                log.debug("Error closing MQ subscription {}: {}", sub.getConsumerGroup(), e.getMessage());
            }
        }
        activeSubscriptions.clear();
        localSubscribers.clear();
        ensuredTopics.clear();
        lastCreateAttemptMs.clear();
        lastWarnLogMs.clear();
        DefaultMQProducer p = this.producer;
        this.producer = null;
        this.rocketMqStarted.set(false);
        if (p != null) {
            try {
                p.shutdown();
            } catch (Exception e) {
                log.debug("Error shutting down RocketMQ producer: {}", e.getMessage());
            }
        }
    }

    public boolean isRocketMqEnabled() {
        return properties.isEnabled() && rocketMqStarted.get() && producer != null;
    }

    public String topic(String suffix) {
        return sanitizeIdentifier(properties.getTopicPrefix() + suffix);
    }

    public String consumerGroup(String suffix) {
        return sanitizeIdentifier(properties.getTopicPrefix() + "cg_" + suffix);
    }

    public String pluginTopic(String pluginId, String suffix) {
        return sanitizeIdentifier(properties.getTopicPrefix() + "plugin_" + pluginId + "_" + suffix);
    }

    public String pluginConsumerGroup(String pluginId, String suffix) {
        return sanitizeIdentifier(properties.getTopicPrefix() + "plugin_" + pluginId + "_cg_" + suffix);
    }

    public static String sanitizeIdentifier(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("RocketMQ identifier cannot be blank");
        }
        String cleaned = raw.trim().replaceAll("[^a-zA-Z0-9_%|-]", "_");
        if (cleaned.length() > 120) {
            cleaned = cleaned.substring(0, 120);
        }
        return cleaned;
    }

    public ObjectMapper objectMapper() {
        return objectMapper;
    }

    public void send(String topic, @Nullable String tag, @Nullable String key, byte[] body) {
        String safeTopic = sanitizeIdentifier(topic);
        byte[] payload = body == null ? new byte[0] : body;
        if (!isRocketMqEnabled()) {
            dispatchLocalAsync(safeTopic, tag, key, payload);
            return;
        }
        ensureTopicExists(safeTopic);
        Message msg = buildRocketMessage(safeTopic, tag, key, payload);
        try {
            Objects.requireNonNull(producer).send(msg);
        } catch (Exception e) {
            ensuredTopics.remove(safeTopic);
            throw new IllegalStateException("Failed to send RocketMQ message to topic " + safeTopic, e);
        }
    }

    public void sendAsync(String topic, @Nullable String tag, @Nullable String key, byte[] body) {
        String safeTopic = sanitizeIdentifier(topic);
        byte[] payload = body == null ? new byte[0] : body;
        if (!isRocketMqEnabled()) {
            dispatchLocalAsync(safeTopic, tag, key, payload);
            return;
        }
        ensureTopicExistsAsync(safeTopic);
        Message msg = buildRocketMessage(safeTopic, tag, key, payload);
        try {
            Objects.requireNonNull(producer).send(msg, new SendCallback() {
                @Override
                public void onSuccess(SendResult sendResult) {
                    ensuredTopics.add(safeTopic);
                }

                @Override
                public void onException(Throwable e) {
                    ensuredTopics.remove(safeTopic);
                    logThrottledWarn(safeTopic, "Async RocketMQ send failed for topic '{}' (key={}): {}",
                            safeTopic, key, e.getMessage());
                }
            });
        } catch (Exception e) {
            ensuredTopics.remove(safeTopic);
            logThrottledWarn(safeTopic, "Failed to enqueue async RocketMQ message to topic '{}': {}",
                    safeTopic, e.getMessage());
        }
    }

    private void ensureTopicExistsAsync(String safeTopic) {
        if (ensuredTopics.contains(safeTopic)) {
            return;
        }
        long now = System.currentTimeMillis();
        Long prev = lastCreateAttemptMs.get(safeTopic);
        if (prev != null && (now - prev) < CREATE_RETRY_INTERVAL_MS) {
            return;
        }
        Thread.ofVirtual().name("sparkle-mq-topic-init-" + safeTopic).start(() -> ensureTopicExists(safeTopic));
    }

    private void ensureTopicExists(String safeTopic) {
        if (ensuredTopics.contains(safeTopic)) {
            return;
        }
        DefaultMQProducer p = this.producer;
        if (p == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean[] shouldAttempt = {false};
        lastCreateAttemptMs.compute(safeTopic, (k, prev) -> {
            if (prev == null || (now - prev) >= CREATE_RETRY_INTERVAL_MS) {
                shouldAttempt[0] = true;
                return now;
            }
            return prev;
        });
        if (!shouldAttempt[0]) {
            return;
        }
        try {
            p.createTopic(TopicValidator.AUTO_CREATE_TOPIC_KEY_TOPIC, safeTopic, DEFAULT_TOPIC_QUEUES, Map.of());
            ensuredTopics.add(safeTopic);
            log.info("Ensured RocketMQ topic '{}' exists ({} queues)", safeTopic, DEFAULT_TOPIC_QUEUES);
        } catch (Exception e) {
            logThrottledWarn("create:" + safeTopic,
                    "Unable to auto-create RocketMQ topic '{}' (is rocketmq-broker registered with NameServer?): {}",
                    safeTopic, e.getMessage());
        }
    }

    private void logThrottledWarn(String bucketKey, String format, Object... args) {
        long now = System.currentTimeMillis();
        boolean[] shouldLog = {false};
        lastWarnLogMs.compute(bucketKey, (k, prev) -> {
            if (prev == null || (now - prev) >= WARN_LOG_INTERVAL_MS) {
                shouldLog[0] = true;
                return now;
            }
            return prev;
        });
        if (shouldLog[0]) {
            log.warn(format, args);
        }
    }

    public void sendJson(String topic, @Nullable String tag, @Nullable String key, Object payload) {
        send(topic, tag, key, serializeJson(payload));
    }

    public void sendJsonAsync(String topic, @Nullable String tag, @Nullable String key, Object payload) {
        sendAsync(topic, tag, key, serializeJson(payload));
    }

    public MqSubscription subscribe(
            String topic,
            String consumerGroup,
            String tagExpression,
            int consumeThreadsMin,
            int consumeThreadsMax,
            MqMessageHandler handler
    ) {
        Objects.requireNonNull(handler, "handler");
        String safeTopic = sanitizeIdentifier(topic);
        String safeGroup = sanitizeIdentifier(consumerGroup);
        String expr = (tagExpression == null || tagExpression.isBlank()) ? "*" : tagExpression.trim();
        int minThreads = Math.max(1, consumeThreadsMin > 0 ? consumeThreadsMin : properties.getDefaultConsumeThreadsMin());
        int maxThreads = Math.max(minThreads, consumeThreadsMax > 0 ? consumeThreadsMax : properties.getDefaultConsumeThreadsMax());

        if (!isRocketMqEnabled()) {
            LocalSubscription local = new LocalSubscription(safeTopic, safeGroup, expr, handler);
            localSubscribers.computeIfAbsent(safeTopic, ignored -> new CopyOnWriteArrayList<>()).add(local);
            activeSubscriptions.add(local);
            return local;
        }

        try {
            ensureTopicExists(safeTopic);
            DefaultMQPushConsumer consumer = new DefaultMQPushConsumer(safeGroup);
            consumer.setNamesrvAddr(properties.getNamesrvAddr());
            consumer.setConsumeFromWhere(ConsumeFromWhere.CONSUME_FROM_LAST_OFFSET);
            consumer.setConsumeThreadMin(minThreads);
            consumer.setConsumeThreadMax(maxThreads);
            consumer.setMaxReconsumeTimes(properties.getMaxReconsumeTimes());
            consumer.subscribe(safeTopic, expr);
            consumer.registerMessageListener((MessageListenerConcurrently) (msgs, ctx) -> {
                for (MessageExt ext : msgs) {
                    MqMessage wrapped = new MqMessage(
                            ext.getTopic(),
                            ext.getTags(),
                            ext.getKeys(),
                            ext.getMsgId(),
                            ext.getBody(),
                            ext.getReconsumeTimes()
                    );
                    try {
                        handler.onMessage(wrapped);
                    } catch (Exception e) {
                        log.warn("RocketMQ consumer '{}' failed on topic '{}' msgId={} (retry {}): {}",
                                safeGroup, safeTopic, ext.getMsgId(), ext.getReconsumeTimes(), e.getMessage());
                        return ConsumeConcurrentlyStatus.RECONSUME_LATER;
                    }
                }
                return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
            });
            consumer.start();
            log.info("Started RocketMQ push consumer '{}' on topic '{}' (tag='{}', threads={}-{})",
                    safeGroup, safeTopic, expr, minThreads, maxThreads);
            RocketMqSubscription sub = new RocketMqSubscription(safeTopic, safeGroup, consumer);
            activeSubscriptions.add(sub);
            return sub;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to start RocketMQ consumer '" + safeGroup + "' on topic '" + safeTopic + "'", e);
        }
    }

    public <T> T deserializeJson(MqMessage message, Class<T> type) {
        try {
            return objectMapper.readValue(message.body(), type);
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to deserialize MQ message into " + type.getSimpleName(), e);
        }
    }

    private byte[] serializeJson(Object payload) {
        try {
            if (payload instanceof String s) {
                return s.getBytes(StandardCharsets.UTF_8);
            }
            return objectMapper.writeValueAsBytes(payload);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize MQ payload", e);
        }
    }

    private static Message buildRocketMessage(String topic, @Nullable String tag, @Nullable String key, byte[] body) {
        Message msg = new Message(topic, tag == null ? "" : tag, body);
        if (key != null && !key.isBlank()) {
            msg.setKeys(key);
        }
        return msg;
    }

    private void dispatchLocalAsync(String topic, @Nullable String tag, @Nullable String key, byte[] body) {
        List<LocalSubscription> subs = localSubscribers.get(topic);
        if (subs == null || subs.isEmpty()) {
            return;
        }
        String msgId = "local-" + UUID.randomUUID();
        MqMessage msg = new MqMessage(topic, tag, key, msgId, body, 0);
        for (LocalSubscription sub : subs) {
            if (!sub.isActive() || !sub.matchesTag(tag)) {
                continue;
            }
            Thread.startVirtualThread(() -> {
                try {
                    sub.handler.onMessage(msg);
                } catch (Exception e) {
                    log.warn("Local MQ fallback consumer '{}' failed on topic '{}': {}",
                            sub.consumerGroup, topic, e.getMessage(), e);
                }
            });
        }
    }

    private final class RocketMqSubscription implements MqSubscription {
        private final String topic;
        private final String consumerGroup;
        private final DefaultMQPushConsumer consumer;
        private final AtomicBoolean active = new AtomicBoolean(true);

        private RocketMqSubscription(String topic, String consumerGroup, DefaultMQPushConsumer consumer) {
            this.topic = topic;
            this.consumerGroup = consumerGroup;
            this.consumer = consumer;
        }

        @Override
        public String getTopic() {
            return topic;
        }

        @Override
        public String getConsumerGroup() {
            return consumerGroup;
        }

        @Override
        public boolean isActive() {
            return active.get();
        }

        @Override
        public void close() {
            if (active.compareAndSet(true, false)) {
                activeSubscriptions.remove(this);
                consumer.shutdown();
            }
        }
    }

    private final class LocalSubscription implements MqSubscription {
        private final String topic;
        private final String consumerGroup;
        private final Set<String> allowedTags;
        private final boolean wildcard;
        private final MqMessageHandler handler;
        private final AtomicBoolean active = new AtomicBoolean(true);

        private LocalSubscription(String topic, String consumerGroup, String tagExpression, MqMessageHandler handler) {
            this.topic = topic;
            this.consumerGroup = consumerGroup;
            this.handler = handler;
            if ("*".equals(tagExpression)) {
                this.wildcard = true;
                this.allowedTags = Set.of();
            } else {
                this.wildcard = false;
                this.allowedTags = Arrays.stream(tagExpression.split("\\|\\|"))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .map(s -> s.toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());
            }
        }

        boolean matchesTag(@Nullable String tag) {
            if (wildcard) {
                return true;
            }
            return tag != null && allowedTags.contains(tag.trim().toLowerCase(Locale.ROOT));
        }

        @Override
        public String getTopic() {
            return topic;
        }

        @Override
        public String getConsumerGroup() {
            return consumerGroup;
        }

        @Override
        public boolean isActive() {
            return active.get();
        }

        @Override
        public void close() {
            if (active.compareAndSet(true, false)) {
                activeSubscriptions.remove(this);
                var list = localSubscribers.get(topic);
                if (list != null) {
                    list.remove(this);
                }
            }
        }
    }
}
