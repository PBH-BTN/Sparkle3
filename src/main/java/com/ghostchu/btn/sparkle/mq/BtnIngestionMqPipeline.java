package com.ghostchu.btn.sparkle.mq;

import com.ghostchu.btn.sparkle.controller.ping.dto.BtnBan;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnSwarm;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import com.ghostchu.btn.sparkle.service.IBanHistoryService;
import com.ghostchu.btn.sparkle.service.IClientDiscoveryService;
import com.ghostchu.btn.sparkle.service.ISwarmTrackerService;
import com.ghostchu.btn.sparkle.service.points.PointAwardBatcher;
import com.ghostchu.btn.sparkle.service.points.PointAwardBucket;
import com.ghostchu.btn.sparkle.service.points.PointAwardContext;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskKind;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Decouples BTN hot-path ingestion workloads ({@code /ping/syncSwarm}, {@code /ping/syncBanHistory},
 * and {@code ClientDiscovery}) from HTTP request threads onto Apache RocketMQ topics for peak-shaving,
 * backpressure, and automatic retry.
 */
@Service
@Slf4j
public class BtnIngestionMqPipeline {
    public static final String SWARM_TASK_ID = "mq-btn-swarm-ingest";
    public static final String BAN_TASK_ID = "mq-btn-ban-ingest";
    public static final String CLIENT_DISCOVERY_TASK_ID = "mq-btn-client-discovery";

    public record SwarmIngestMessage(long userAppId, long userId, List<BtnSwarm> swarms) {
    }

    public record BanIngestMessage(String remoteAddr, long userAppId, long userId, List<BtnBan> bans) {
    }

    public record PeerIdentityPair(@Nullable String peerId, @Nullable String clientName) {
    }

    public record ClientDiscoveryMessage(long userAppId, List<PeerIdentityPair> peers) {
    }

    private final SparkleMqService mqService;
    private final ISwarmTrackerService swarmTrackerService;
    private final IBanHistoryService banHistoryService;
    private final IClientDiscoveryService clientDiscoveryService;
    private final PointAwardContext pointAwardContext;
    private final PointAwardBatcher pointAwardBatcher;
    private final @Nullable TaskStatusService taskStatusService;

    @Autowired
    public BtnIngestionMqPipeline(
            SparkleMqService mqService,
            ISwarmTrackerService swarmTrackerService,
            IBanHistoryService banHistoryService,
            IClientDiscoveryService clientDiscoveryService,
            PointAwardContext pointAwardContext,
            PointAwardBatcher pointAwardBatcher,
            @Autowired(required = false) @Nullable TaskStatusService taskStatusService
    ) {
        this.mqService = mqService;
        this.swarmTrackerService = swarmTrackerService;
        this.banHistoryService = banHistoryService;
        this.clientDiscoveryService = clientDiscoveryService;
        this.pointAwardContext = pointAwardContext;
        this.pointAwardBatcher = pointAwardBatcher;
        this.taskStatusService = taskStatusService;
        registerTasks();
    }

    private void registerTasks() {
        if (taskStatusService == null) {
            return;
        }
        boolean enabled = mqService.isRocketMqEnabled();
        taskStatusService.ensure(new TaskDefinition(
                SWARM_TASK_ID,
                TaskGroup.SYNC,
                TaskKind.ASYNC,
                "admin.tasks.items.mq-btn-swarm-ingest.name",
                "admin.tasks.items.mq-btn-swarm-ingest.description",
                TaskScheduleType.EVENT,
                "", 0L, 0L, null, enabled
        ));
        taskStatusService.ensure(new TaskDefinition(
                BAN_TASK_ID,
                TaskGroup.SYNC,
                TaskKind.ASYNC,
                "admin.tasks.items.mq-btn-ban-ingest.name",
                "admin.tasks.items.mq-btn-ban-ingest.description",
                TaskScheduleType.EVENT,
                "", 0L, 0L, null, enabled
        ));
        taskStatusService.ensure(new TaskDefinition(
                CLIENT_DISCOVERY_TASK_ID,
                TaskGroup.SYNC,
                TaskKind.ASYNC,
                "admin.tasks.items.mq-btn-client-discovery.name",
                "admin.tasks.items.mq-btn-client-discovery.description",
                TaskScheduleType.EVENT,
                "", 0L, 0L, null, enabled
        ));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startConsumers() {
        if (!mqService.isRocketMqEnabled()) {
            return;
        }
        if (taskStatusService != null) {
            taskStatusService.setEnabled(SWARM_TASK_ID, true);
            taskStatusService.setEnabled(BAN_TASK_ID, true);
            taskStatusService.setEnabled(CLIENT_DISCOVERY_TASK_ID, true);
        }
        mqService.subscribe(
                mqService.topic(SparkleMqTopics.BTN_SWARM_INGEST),
                mqService.consumerGroup(SparkleMqTopics.BTN_SWARM_INGEST),
                "*",
                4,
                16,
                this::consumeSwarmIngest
        );
        mqService.subscribe(
                mqService.topic(SparkleMqTopics.BTN_BAN_INGEST),
                mqService.consumerGroup(SparkleMqTopics.BTN_BAN_INGEST),
                "*",
                4,
                16,
                this::consumeBanIngest
        );
        mqService.subscribe(
                mqService.topic(SparkleMqTopics.BTN_CLIENT_DISCOVERY),
                mqService.consumerGroup(SparkleMqTopics.BTN_CLIENT_DISCOVERY),
                "*",
                2,
                8,
                this::consumeClientDiscovery
        );
    }

    public boolean isEnabled() {
        return mqService.isRocketMqEnabled();
    }

    public void publishSwarmIngest(long userAppId, long userId, List<BtnSwarm> swarms) {
        if (swarms == null || swarms.isEmpty()) {
            return;
        }
        mqService.sendJsonAsync(
                mqService.topic(SparkleMqTopics.BTN_SWARM_INGEST),
                "SWARM",
                String.valueOf(userAppId),
                new SwarmIngestMessage(userAppId, userId, List.copyOf(swarms))
        );
    }

    public void publishBanIngest(String remoteAddr, long userAppId, long userId, List<BtnBan> bans) {
        if (bans == null || bans.isEmpty()) {
            return;
        }
        mqService.sendJsonAsync(
                mqService.topic(SparkleMqTopics.BTN_BAN_INGEST),
                "BAN",
                String.valueOf(userAppId),
                new BanIngestMessage(remoteAddr, userAppId, userId, List.copyOf(bans))
        );
    }

    public void publishClientDiscovery(long userAppId, List<Pair<String, String>> peers) {
        if (peers == null || peers.isEmpty()) {
            return;
        }
        List<PeerIdentityPair> payload = peers.stream()
                .map(p -> new PeerIdentityPair(p.getLeft(), p.getRight()))
                .toList();
        mqService.sendJsonAsync(
                mqService.topic(SparkleMqTopics.BTN_CLIENT_DISCOVERY),
                "DISCOVERY",
                String.valueOf(userAppId),
                new ClientDiscoveryMessage(userAppId, payload)
        );
    }

    void consumeSwarmIngest(MqMessage message) {
        var run = taskStatusService == null ? null : taskStatusService.begin(SWARM_TASK_ID, "EVENT");
        try {
            SwarmIngestMessage payload = mqService.deserializeJson(message, SwarmIngestMessage.class);
            if (payload.swarms() == null || payload.swarms().isEmpty()) {
                if (run != null) run.skipped("Empty swarm batch");
                return;
            }
            pointAwardContext.begin("SWARM_TRACKER");
            try {
                swarmTrackerService.syncSwarm(payload.userAppId(), payload.userId(), payload.swarms());
                PointAwardBucket bucket = pointAwardContext.finish();
                pointAwardBatcher.enqueue(bucket);
            } catch (RuntimeException e) {
                pointAwardContext.clear();
                throw e;
            }
            if (run != null) {
                run.success("Ingested " + payload.swarms().size() + " swarm record(s) for app " + payload.userAppId());
            }
        } catch (Exception e) {
            if (run != null) run.failure(e);
            throw e;
        }
    }

    void consumeBanIngest(MqMessage message) {
        var run = taskStatusService == null ? null : taskStatusService.begin(BAN_TASK_ID, "EVENT");
        try {
            BanIngestMessage payload = mqService.deserializeJson(message, BanIngestMessage.class);
            if (payload.bans() == null || payload.bans().isEmpty()) {
                if (run != null) run.skipped("Empty ban history batch");
                return;
            }
            pointAwardContext.begin("BAN_HISTORY");
            try {
                banHistoryService.syncBanHistory(payload.remoteAddr(), payload.userAppId(), payload.userId(), payload.bans());
                PointAwardBucket bucket = pointAwardContext.finish();
                pointAwardBatcher.enqueue(bucket);
            } catch (RuntimeException e) {
                pointAwardContext.clear();
                throw e;
            }
            if (run != null) {
                run.success("Ingested " + payload.bans().size() + " ban history record(s) for app " + payload.userAppId());
            }
        } catch (Exception e) {
            if (run != null) run.failure(e);
            throw e;
        }
    }

    void consumeClientDiscovery(MqMessage message) {
        var run = taskStatusService == null ? null : taskStatusService.begin(CLIENT_DISCOVERY_TASK_ID, "EVENT");
        try {
            ClientDiscoveryMessage payload = mqService.deserializeJson(message, ClientDiscoveryMessage.class);
            if (payload.peers() == null || payload.peers().isEmpty()) {
                if (run != null) run.skipped("Empty client discovery batch");
                return;
            }
            List<Pair<String, String>> pairs = payload.peers().stream()
                    .map(p -> Pair.of(p.peerId() == null ? "" : p.peerId(), p.clientName() == null ? "" : p.clientName()))
                    .toList();
            clientDiscoveryService.handleClientDiscovery(payload.userAppId(), pairs);
            if (run != null) {
                run.success("Processed " + pairs.size() + " client discovery item(s) for app " + payload.userAppId());
            }
        } catch (Exception e) {
            if (run != null) run.failure(e);
            throw e;
        }
    }
}
