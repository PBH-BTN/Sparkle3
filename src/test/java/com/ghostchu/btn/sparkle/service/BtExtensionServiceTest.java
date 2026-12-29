package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.BtExtensionSettings;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtExtensionSettings.Node;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.BtExtensionMapper;
import com.ghostchu.btn.sparkle.mq.RocketMqProperties;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.springframework.mock.env.MockEnvironment;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BtExtensionServiceTest {
    private final DatabaseConfigService config = mock(DatabaseConfigService.class);
    private final BtExtensionMapper mapper = mock(BtExtensionMapper.class);
    private final BtExtensionService service = new BtExtensionService(config, mapper, mock(BtCatalogImporter.class));

    @Test
    void hidesCredentialsAndDoesNotForwardThemToChangedOrigins() throws Exception {
        when(config.getRawValues(any())).thenReturn(Map.of(BtExtensionService.KEY, """
                {"visible":false,"enabled":true,"catalog":true,"minutes":5,"seconds":10,"trackers":[],
                 "nodes":[{"url":"https://example.org","token":"abcdefghijklmnop"}]}
                """));
        assertTrue(service.read().fillName());
        assertNull(service.read().nodes().getFirst().token());
        service.save(service.read(), 1L);
        verify(config).updateSensitive(anyString(), contains("abcdefghijklmnop"), eq(1L));
        assertThrows(BusinessException.class, () -> service.save(new BtExtensionSettings(true, true, true, false, 1, 10,
                List.of(), List.of(new Node("https://example.net", ""))), 1L));
        assertFalse(service.trend(7).visible());
        assertThrows(BusinessException.class, () -> service.trend(2));
        verifyNoInteractions(mapper);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @SuppressWarnings("unchecked")
    void importsOnlyCompleteCatalogRows(boolean gzip) throws Exception {
        var file = java.nio.file.Files.createTempFile("catalog-test", ".sqlite");
        String hash = "a".repeat(40);
        try (var db = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file);
             var sql = db.createStatement()) {
            sql.execute("CREATE TABLE torrents(info_hash TEXT PRIMARY KEY, name TEXT, size INTEGER) WITHOUT ROWID");
            sql.execute("INSERT INTO torrents VALUES ('" + hash + "','sample',123),('bad',null,null)");
        }
        var bytes = java.nio.file.Files.readAllBytes(file);
        java.nio.file.Files.delete(file);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/catalog", exchange -> {
            try (exchange) {
                if (!"gzip".equals(exchange.getRequestHeaders().getFirst("Accept-Encoding"))) {
                    exchange.sendResponseHeaders(406, -1);
                    return;
                }
                if (gzip) exchange.getResponseHeaders().set("Content-Encoding", "gzip");
                exchange.sendResponseHeaders(200, gzip ? 0 : bytes.length);
                try (var out = gzip ? new java.util.zip.GZIPOutputStream(exchange.getResponseBody()) : exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
        });
        var props = new RocketMqProperties();
        String namesrv = System.getenv("SPARKLE_ROCKETMQ_TEST_NAMESRV");
        props.setEnabled(namesrv != null && !namesrv.isBlank());
        if (props.isEnabled()) props.setNamesrvAddr(namesrv);
        String prefix = "sparkle_test_" + java.util.UUID.randomUUID().toString().replace("-", "") + "_";
        props.setTopicPrefix(prefix);
        props.setProducerGroup(prefix + "producer");
        var mq = new SparkleMqService(props);
        server.start();
        try {
            mq.start();
            new BtCatalogConsumer(mq, service, new BtClassifierService(config, mapper), mapper,
                    mock(org.springframework.data.redis.core.RedisTemplate.class),
                    new TaskStatusService(new MockEnvironment())).afterSingletonsInstantiated();
            when(config.getRawValues(List.of(BtClassifierService.KEY))).thenReturn(Map.of(BtClassifierService.KEY, """
                    {"enabled":true,"tags":["Example"],"rules":[
                      {"enabled":true,"any":["SAMPLE"],"all":[],"exclude":[],"extensions":[],"tags":["Example"],"stop":false}
                    ]}
                    """));
            var importer = new BtCatalogImporter(mq);
            importer.download(new Node("http://127.0.0.1:" + server.getAddress().getPort(), "test"));
            verify(mapper, timeout(props.isEnabled() ? 30000 : 3000)).enrich(List.of(new BtExtensionMapper.Metadata(
                    com.ghostchu.btn.sparkle.util.InfoHashUtil.getHashedIdentifier(hash), hash, "sample", 123L, "[\"Example\"]")));
        } finally {
            mq.shutdown();
            server.stop(0);
        }
    }

    @Test
    void rejectsTruncatedGzipBeforeImport() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        try (var gzip = new java.util.zip.GZIPOutputStream(bytes)) {
            gzip.write(new byte[8192]);
        }
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/catalog", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Encoding", "gzip");
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write(bytes.toByteArray(), 0, bytes.size() - 4);
            }
        });
        server.start();
        try {
            var mq = mock(SparkleMqService.class);
            var node = new Node("http://127.0.0.1:" + server.getAddress().getPort(), "test");
            assertThrows(java.io.IOException.class, () -> new BtCatalogImporter(mq).download(node));
            verifyNoInteractions(mq);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void pendingBatchesUseCurrentSwitchesAndPropagateFailures() throws Exception {
        var mq = new SparkleMqService(new RocketMqProperties());
        var classifier = mock(BtClassifierService.class);
        var policy = mock(BtClassifierService.Policy.class);
        when(classifier.forImport()).thenReturn(policy);
        when(policy.classifyForImport("sample", 12))
                .thenReturn(new BtClassifierService.Policy.Classification(false, "[\"film\"]"));
        var consumer = new BtCatalogConsumer(mq, service, classifier, mapper,
                mock(org.springframework.data.redis.core.RedisTemplate.class), new TaskStatusService(new MockEnvironment()));
        String hash = "a".repeat(40);
        var batch = new BtCatalogImporter.Batch(List.of(new BtCatalogImporter.Entry(hash, "sample", 12)));
        var message = new com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage("test", null, null, "1",
                mq.objectMapper().writeValueAsBytes(batch), 0);
        String raw = """
                {"visible":false,"enabled":true,"catalog":false,"fillName":false,"minutes":5,"seconds":10,"trackers":[],"nodes":[]}
                """;
        when(config.getRawValues(any())).thenReturn(Map.of(BtExtensionService.KEY, raw))
                .thenReturn(Map.of(BtExtensionService.KEY, raw.replace("catalog\":false", "catalog\":true")));
        consumer.consume(message);
        verifyNoInteractions(mapper, classifier);
        consumer.consume(message);
        verify(mapper).enrich(List.of(new BtExtensionMapper.Metadata(
                com.ghostchu.btn.sparkle.util.InfoHashUtil.getHashedIdentifier(hash), hash, null, 12, "[\"film\"]")));
        when(mapper.enrich(anyList())).thenThrow(new IllegalStateException("sensitive"));
        var error = assertThrows(IllegalStateException.class, () -> consumer.consume(message));
        assertFalse(error.getMessage().contains("sensitive"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void skipsEntriesMatchedAsDiscardedWithoutWritingToDatabase() throws Exception {
        var mq = new SparkleMqService(new RocketMqProperties());
        var classifier = mock(BtClassifierService.class);
        var policy = mock(BtClassifierService.Policy.class);
        when(classifier.forImport()).thenReturn(policy);
        when(policy.classifyForImport("blocked-item", 12))
                .thenReturn(new BtClassifierService.Policy.Classification(true, null));
        when(policy.classifyForImport("allowed-item", 34))
                .thenReturn(new BtClassifierService.Policy.Classification(false, "[\"ok\"]"));
        var consumer = new BtCatalogConsumer(mq, service, classifier, mapper,
                mock(org.springframework.data.redis.core.RedisTemplate.class), new TaskStatusService(new MockEnvironment()));
        String blockedHash = "a".repeat(40);
        String allowedHash = "b".repeat(40);
        var batch = new BtCatalogImporter.Batch(List.of(
                new BtCatalogImporter.Entry(blockedHash, "blocked-item", 12),
                new BtCatalogImporter.Entry(allowedHash, "allowed-item", 34)
        ));
        var message = new com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage("test", null, null, "1",
                mq.objectMapper().writeValueAsBytes(batch), 0);
        when(config.getRawValues(any())).thenReturn(Map.of(BtExtensionService.KEY, """
                {"visible":false,"enabled":true,"catalog":true,"fillName":true,"minutes":5,"seconds":10,"trackers":[],"nodes":[]}
                """));
        consumer.consume(message);
        verify(mapper).enrich(List.of(new BtExtensionMapper.Metadata(
                com.ghostchu.btn.sparkle.util.InfoHashUtil.getHashedIdentifier(allowedHash), allowedHash, "allowed-item", 34, "[\"ok\"]")));
    }

    @Test
    void sendsNodePolicyEvenWhenCollectionIsDisabled() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var received = new java.util.concurrent.atomic.AtomicReference<byte[]>();
        server.createContext("/v1/snapshot", exchange -> {
            received.set(exchange.getRequestBody().readAllBytes());
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try {
            var json = new tools.jackson.databind.ObjectMapper();
            var node = new Node("http://127.0.0.1:" + server.getAddress().getPort(), "abcdefghijklmnop");
            var trackers = List.of("udp://example.org:1234/announce");
            var settings = new BtExtensionSettings(false, false, false, false, 5, 17, trackers, List.of(node));
            when(config.getRawValues(any())).thenReturn(Map.of(BtExtensionService.KEY, json.writeValueAsString(settings)));
            service.refresh();
            var payload = json.readTree(received.get());
            assertFalse(payload.get("enabled").asBoolean());
            assertEquals(17, payload.get("seconds").asInt());
            assertEquals(json.valueToTree(trackers), payload.get("trackers"));
            assertEquals(1024, payload.get("metadataWorkers").asInt());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void pullsWithoutAcknowledgement() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var requests = new AtomicInteger();
        String id = "a".repeat(32);
        server.createContext("/v1/snapshot", exchange -> {
            requests.incrementAndGet();
            byte[] bytes = ("{\"id\":\"" + id + "\",\"hour\":12,\"counts\":{\"ut_pex\":5}}").getBytes();
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            Node node = new Node("http://127.0.0.1:" + server.getAddress().getPort(), "test");
            service.pull(node, new byte[0], 12);
            verify(mapper).receive(eq(12L), eq(id), eq(List.of(new BtExtensionMapper.ExtensionCount("ut_pex", 5))));
            assertEquals(1, requests.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void trendUsesContinuousAggregateAndFallsBackOnFailure() throws Exception {
        when(config.getRawValues(any())).thenReturn(Map.of(BtExtensionService.KEY, """
                {"visible":true,"enabled":true,"catalog":true,"minutes":5,"seconds":10,"trackers":[],"nodes":[]}
                """));
        when(mapper.aggregateAvailable()).thenReturn(true);
        var fallbackPoints = List.of(new com.ghostchu.btn.sparkle.controller.ui.dto.BtExtensionModels.Point(0, "ut_pex", 10));
        when(mapper.trend(anyLong(), anyLong(), eq(24), eq(true))).thenThrow(new IllegalStateException("view unavailable"));
        when(mapper.trend(anyLong(), anyLong(), eq(24), eq(false))).thenReturn(fallbackPoints);
        var trend = service.trend(7);
        assertTrue(trend.visible());
        assertEquals(fallbackPoints, trend.points());
        verify(mapper).trend(anyLong(), anyLong(), eq(24), eq(true));
        verify(mapper).trend(anyLong(), anyLong(), eq(24), eq(false));
    }
}
