package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.mq.SparkleMqTopics;
import com.ghostchu.btn.sparkle.plugin.api.SwarmIngestionListener;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskKind;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Asynchronous event dispatcher for post-commit swarm tracker ingestion batches.
 * Routes batches through Apache RocketMQ when enabled so plugin processing never blocks
 * ingestion threads and benefits from durable buffering and retry; falls back to virtual
 * threads when RocketMQ is disabled.
 */
@Service
@Slf4j
public class SwarmIngestionEventBus {
    public static final String TASK_ID = "plugin-swarm-ingestion-dispatch";

    private record RegisteredListener(String pluginId, SwarmIngestionListener listener) {
    }

    public record SwarmRowEvent(
            long userappsId,
            @Nullable String userDownloader,
            long torrentId,
            String peerIp,
            int peerPort,
            @Nullable String peerId,
            @Nullable String peerClientName,
            @Nullable Double peerProgress,
            @Nullable Long fromPeerTraffic,
            @Nullable Long toPeerTraffic,
            @Nullable String flags,
            @Nullable OffsetDateTime firstTimeSeen,
            @Nullable OffsetDateTime lastTimeSeen,
            @Nullable StoredPeerGeoIp peerGeoip
    ) {
        static SwarmRowEvent from(SwarmTracker row) {
            return new SwarmRowEvent(
                    row.getUserappsId(),
                    row.getUserDownloader(),
                    row.getTorrentId(),
                    row.getPeerIp() == null ? "" : row.getPeerIp().getHostAddress(),
                    row.getPeerPort(),
                    row.getPeerId(),
                    row.getPeerClientName(),
                    row.getPeerProgress(),
                    row.getFromPeerTraffic(),
                    row.getToPeerTraffic(),
                    row.getFlags(),
                    row.getFirstTimeSeen(),
                    row.getLastTimeSeen(),
                    row.getPeerGeoip()
            );
        }

        SwarmTracker toSwarmTracker() {
            SwarmTracker t = new SwarmTracker()
                    .setUserappsId(userappsId)
                    .setUserDownloader(userDownloader)
                    .setTorrentId(torrentId)
                    .setPeerPort(peerPort)
                    .setPeerId(peerId)
                    .setPeerClientName(peerClientName)
                    .setPeerProgress(peerProgress)
                    .setFromPeerTraffic(fromPeerTraffic)
                    .setToPeerTraffic(toPeerTraffic)
                    .setFlags(flags)
                    .setFirstTimeSeen(firstTimeSeen)
                    .setLastTimeSeen(lastTimeSeen)
                    .setPeerGeoip(peerGeoip);
            if (peerIp != null && !peerIp.isBlank()) {
                t.setPeerIp(InetAddress.ofLiteral(peerIp));
            }
            return t;
        }
    }

    public record SwarmBatchEvent(long userAppId, long userId, List<SwarmRowEvent> rows) {
    }

    private final CopyOnWriteArrayList<RegisteredListener> listeners = new CopyOnWriteArrayList<>();
    private final @Nullable TaskStatusService taskStatusService;
    private final @Nullable SparkleMqService mqService;

    @Autowired
    public SwarmIngestionEventBus(
            @Autowired(required = false) @Nullable TaskStatusService taskStatusService,
            @Autowired(required = false) @Nullable SparkleMqService mqService
    ) {
        this.taskStatusService = taskStatusService;
        this.mqService = mqService;
        if (this.taskStatusService != null) {
            this.taskStatusService.ensure(new TaskDefinition(
                    TASK_ID,
                    TaskGroup.SYNC,
                    TaskKind.ASYNC,
                    "admin.tasks.items.plugin-swarm-ingestion-dispatch.name",
                    "admin.tasks.items.plugin-swarm-ingestion-dispatch.description",
                    TaskScheduleType.EVENT,
                    "",
                    0L,
                    0L,
                    null,
                    true
            ));
        }
    }

    public SwarmIngestionEventBus(@Nullable TaskStatusService taskStatusService) {
        this(taskStatusService, null);
    }

    public SwarmIngestionEventBus() {
        this(null, null);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startMqConsumer() {
        if (mqService == null || !mqService.isRocketMqEnabled()) {
            return;
        }
        mqService.subscribe(
                mqService.topic(SparkleMqTopics.BTN_SWARM_PLUGIN_EVENT),
                mqService.consumerGroup(SparkleMqTopics.BTN_SWARM_PLUGIN_EVENT),
                "*",
                2,
                8,
                this::consumeBatch
        );
    }

    public void register(String pluginId, SwarmIngestionListener listener) {
        Objects.requireNonNull(pluginId, "pluginId");
        Objects.requireNonNull(listener, "listener");
        if (listeners.stream().noneMatch(e -> pluginId.equals(e.pluginId()) && e.listener() == listener)) {
            listeners.add(new RegisteredListener(pluginId, listener));
        }
    }

    public void unregisterPlugin(String pluginId) {
        if (pluginId == null) {
            return;
        }
        listeners.removeIf(entry -> pluginId.equals(entry.pluginId()));
    }

    public boolean hasListeners() {
        return !listeners.isEmpty();
    }

    public void dispatchAsync(long userAppId, long userId, List<SwarmTracker> rows) {
        if (listeners.isEmpty() || rows == null || rows.isEmpty()) {
            return;
        }
        if (mqService != null && mqService.isRocketMqEnabled()) {
            List<SwarmRowEvent> compact = rows.stream().map(SwarmRowEvent::from).toList();
            mqService.sendJsonAsync(
                    mqService.topic(SparkleMqTopics.BTN_SWARM_PLUGIN_EVENT),
                    "SWARM_INGESTED",
                    String.valueOf(userAppId),
                    new SwarmBatchEvent(userAppId, userId, compact)
            );
            return;
        }
        List<SwarmTracker> snapshot = List.copyOf(rows);
        List<RegisteredListener> active = List.copyOf(listeners);
        Thread.startVirtualThread(() -> deliver(userAppId, userId, snapshot, active));
    }

    private void consumeBatch(MqMessage message) {
        if (listeners.isEmpty() || mqService == null) {
            return;
        }
        SwarmBatchEvent event = mqService.deserializeJson(message, SwarmBatchEvent.class);
        if (event.rows() == null || event.rows().isEmpty()) {
            return;
        }
        List<SwarmTracker> rows = event.rows().stream().map(SwarmRowEvent::toSwarmTracker).toList();
        deliver(event.userAppId(), event.userId(), rows, List.copyOf(listeners));
    }

    void deliver(long userAppId, long userId, List<SwarmTracker> snapshot, List<RegisteredListener> active) {
        var run = taskStatusService == null ? null : taskStatusService.begin(TASK_ID, "EVENT");
        int failed = 0;
        String lastError = null;
        for (RegisteredListener entry : active) {
            try {
                entry.listener().onSwarmIngested(userAppId, userId, snapshot);
            } catch (Exception e) {
                failed++;
                lastError = e.getMessage();
                log.warn("Swarm ingestion listener for plugin '{}' failed: {}", entry.pluginId(), e.getMessage(), e);
            }
        }
        if (run != null) {
            if (failed > 0) {
                run.failure(failed + " plugin swarm listener(s) failed: " + lastError);
            } else {
                run.success("Dispatched " + snapshot.size() + " swarm rows to "
                        + active.size() + " plugin listener(s)");
            }
        }
    }
}
