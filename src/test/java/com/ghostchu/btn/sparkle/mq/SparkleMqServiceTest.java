package com.ghostchu.btn.sparkle.mq;

import com.ghostchu.btn.sparkle.controller.ping.dto.BtnBan;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnSwarm;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import com.ghostchu.btn.sparkle.plugin.runtime.DefaultPluginMqClient;
import com.ghostchu.btn.sparkle.service.IBanHistoryService;
import com.ghostchu.btn.sparkle.service.IClientDiscoveryService;
import com.ghostchu.btn.sparkle.service.ISwarmTrackerService;
import com.ghostchu.btn.sparkle.service.points.PointAwardBatcher;
import com.ghostchu.btn.sparkle.service.points.PointAwardContext;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SparkleMqServiceTest {

    @Test
    void sanitizesRocketMqIdentifiersAndRoutesLocalFallbackByTag() throws Exception {
        RocketMqProperties props = new RocketMqProperties();
        props.setEnabled(false);
        props.setTopicPrefix("sparkle3_");

        SparkleMqService mq = new SparkleMqService(props);
        assertThat(mq.isRocketMqEnabled()).isFalse();
        assertThat(mq.pluginTopic("qbt-badpeers-detector", "probe.tasks"))
                .isEqualTo("sparkle3_plugin_qbt-badpeers-detector_probe_tasks");
        assertThat(SparkleMqService.sanitizeIdentifier("my.bad topic/name"))
                .isEqualTo("my_bad_topic_name");

        DefaultPluginMqClient pluginClient = new DefaultPluginMqClient(
                "qbt-badpeers-detector",
                getClass().getClassLoader(),
                mq
        );

        String topic = pluginClient.pluginTopic("probe_tasks");
        String group = pluginClient.pluginConsumerGroup("prober");
        List<String> received = new CopyOnWriteArrayList<>();
        CountDownLatch latch = new CountDownLatch(1);

        var sub = pluginClient.subscribe(topic, group, "PROBE", 1, 2, msg -> {
            received.add(msg.bodyAsString());
            latch.countDown();
        });
        assertThat(sub.isActive()).isTrue();

        pluginClient.sendJsonAsync(topic, "OTHER_TAG", "k1", Map.of("ignored", true));
        pluginClient.sendJsonAsync(topic, "PROBE", "198.51.100.42", Map.of("ip", "198.51.100.42"));

        assertThat(latch.await(3, TimeUnit.SECONDS)).isTrue();
        assertThat(received).hasSize(1);
        assertThat(received.getFirst()).contains("198.51.100.42");

        pluginClient.closeAllSubscriptions();
        assertThat(sub.isActive()).isFalse();
        mq.shutdown();
    }

    @Test
    void btnIngestionPipelineConsumesSwarmBanAndClientDiscoveryMessages() throws Exception {
        RocketMqProperties props = new RocketMqProperties();
        props.setEnabled(false);
        SparkleMqService mq = new SparkleMqService(props);

        ISwarmTrackerService swarmService = mock(ISwarmTrackerService.class);
        IBanHistoryService banService = mock(IBanHistoryService.class);
        IClientDiscoveryService discoveryService = mock(IClientDiscoveryService.class);
        PointAwardContext awardContext = mock(PointAwardContext.class);
        PointAwardBatcher awardBatcher = mock(PointAwardBatcher.class);
        TaskStatusService taskStatus = new TaskStatusService(new MockEnvironment());

        BtnIngestionMqPipeline pipeline = new BtnIngestionMqPipeline(
                mq, swarmService, banService, discoveryService, awardContext, awardBatcher, taskStatus
        );

        BtnSwarm swarm = new BtnSwarm();
        swarm.setPeerIp("198.51.100.42");
        swarm.setPeerId("-qB4650-123456");
        swarm.setClientName("qBittorrent/4.6.5");
        swarm.setLastTimeSeen(Timestamp.from(Instant.now()));
        byte[] swarmBytes = mq.objectMapper().writeValueAsBytes(
                new BtnIngestionMqPipeline.SwarmIngestMessage(10L, 20L, List.of(swarm))
        );
        pipeline.consumeSwarmIngest(new MqMessage("t", "SWARM", "10", "m1", swarmBytes, 0));
        verify(awardContext).begin("SWARM_TRACKER");
        verify(swarmService).syncSwarm(eq(10L), eq(20L), any());

        BtnBan ban = new BtnBan();
        ban.setPeerIp("198.51.100.42");
        ban.setBanAt(Timestamp.from(Instant.now()));
        byte[] banBytes = mq.objectMapper().writeValueAsBytes(
                new BtnIngestionMqPipeline.BanIngestMessage("203.0.113.1", 10L, 20L, List.of(ban))
        );
        pipeline.consumeBanIngest(new MqMessage("t", "BAN", "10", "m2", banBytes, 0));
        verify(awardContext).begin("BAN_HISTORY");
        verify(banService).syncBanHistory(eq("203.0.113.1"), eq(10L), eq(20L), any());

        byte[] discBytes = mq.objectMapper().writeValueAsBytes(
                new BtnIngestionMqPipeline.ClientDiscoveryMessage(
                        10L,
                        List.of(new BtnIngestionMqPipeline.PeerIdentityPair("-qB4650-", "qBittorrent/4.6.5"))
                )
        );
        pipeline.consumeClientDiscovery(new MqMessage("t", "DISCOVERY", "10", "m3", discBytes, 0));
        verify(discoveryService).handleClientDiscovery(eq(10L), any());
    }
}
