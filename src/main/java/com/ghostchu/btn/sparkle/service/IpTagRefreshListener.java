package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.mq.SparkleMqTopics;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
@Slf4j
@RequiredArgsConstructor
public class IpTagRefreshListener {
    private final IpTagSubscriptions subscriptions;
    private final ConcurrentMap<Long, Boolean> pending = new ConcurrentHashMap<>();
    @Autowired(required = false)
    private @Nullable SparkleMqService mqService;

    public record TagRefreshMessage(long tagId) {
    }

    public Set<Long> activeIds() {
        return Set.copyOf(pending.keySet());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startMqConsumer() {
        if (mqService == null || !mqService.isRocketMqEnabled()) {
            return;
        }
        mqService.subscribe(
                mqService.topic(SparkleMqTopics.BTN_IP_TAG_REFRESH),
                mqService.consumerGroup(SparkleMqTopics.BTN_IP_TAG_REFRESH),
                "*",
                2,
                4,
                this::consumeRefresh
        );
    }

    @TransactionalEventListener
    public void afterCommit(IpTagService.RefreshRequested event) {
        long id = event.tagId();
        if (mqService != null && mqService.isRocketMqEnabled()) {
            pending.put(id, true);
            mqService.sendJsonAsync(
                    mqService.topic(SparkleMqTopics.BTN_IP_TAG_REFRESH),
                    "REFRESH",
                    String.valueOf(id),
                    new TagRefreshMessage(id)
            );
            return;
        }
        // A save during a download needs one more pass with the latest source list.
        if (pending.put(id, true) != null) return;
        Thread.startVirtualThread(() -> {
            do {
                pending.put(id, false);
                try {
                    subscriptions.refreshTag(id);
                } catch (RuntimeException error) {
                    log.warn("IP tag {} refresh failed ({})", id, error.getClass().getSimpleName());
                }
            } while (!pending.remove(id, false));
        });
    }

    private void consumeRefresh(MqMessage message) {
        if (mqService == null) {
            return;
        }
        TagRefreshMessage payload = mqService.deserializeJson(message, TagRefreshMessage.class);
        long id = payload.tagId();
        pending.put(id, false);
        try {
            subscriptions.refreshTag(id);
        } finally {
            pending.remove(id);
        }
    }
}
