package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.BtExtensionSettings;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtExtensionSettings.Node;
import com.ghostchu.btn.sparkle.controller.ui.dto.BtExtensionModels.Point;
import com.ghostchu.btn.sparkle.controller.ui.dto.BtExtensionModels.Trend;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.BtExtensionMapper;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class BtExtensionService {
    static final String KEY = "sparkle.bt-extensions.credentials";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long AGGREGATE_ACCESS_CACHE_MILLIS = 60_000L;
    private final DatabaseConfigService config;
    private final BtExtensionMapper mapper;
    private final BtCatalogImporter importer;
    private final Map<Integer, Trend> cache = new ConcurrentHashMap<>();
    private volatile long nextPoll;
    private long nextRollup;
    private volatile Boolean aggregateAccessible;
    private volatile long aggregateAccessCheckedAt;

    private BtExtensionSettings settings() {
        String raw = config.getRawValues(List.of(KEY)).getOrDefault(KEY, "");
        String override = config.getExternalOverride(KEY, raw);
        if (override != null) raw = override;
        return raw.isBlank() ? new BtExtensionSettings(false, true, true, true, 5, 10, List.of("udp://tracker.opentrackr.org:1337/announce"), List.of())
                : JSON.readValue(raw, BtExtensionSettings.class);
    }

    public BtExtensionSettings read() {
        var s = settings();
        return new BtExtensionSettings(s.visible(), s.enabled(), s.catalog(), s.fillName(), s.minutes(), s.seconds(), s.trackers(),
                s.nodes().stream().map(node -> new Node(node.url(), null)).toList(),
                s.metadataWorkers(), s.metadataQueue(), s.announceConcurrency(), s.announceQueue(),
                s.observedQueue(), s.dhtPeers(), s.trackerPeers(), s.handshakeConcurrency(),
                s.metadataDialSeconds(), s.metadataPieceSeconds(), s.metadataTotalSeconds(),
                s.trackerTimeoutSeconds(), s.dhtAnnounceSeconds(), s.handshakeTimeoutSeconds());
    }

    @Transactional(rollbackFor = Exception.class)
    public void save(BtExtensionSettings s, Long operator) throws BusinessException {
        if (s.minutes() < 1 || s.minutes() > 60 || s.seconds() < 5 || s.seconds() > 3600
                || s.nodes() == null || s.trackers() == null
                || s.metadataWorkers() < 1 || s.metadataWorkers() > 8192
                || s.metadataQueue() < 16 || s.metadataQueue() > 65536
                || s.announceConcurrency() < 1 || s.announceConcurrency() > 256
                || s.announceQueue() < 16 || s.announceQueue() > 65536
                || s.observedQueue() < 64 || s.observedQueue() > 65536
                || s.dhtPeers() < 1 || s.dhtPeers() > 256
                || s.trackerPeers() < 1 || s.trackerPeers() > 256
                || s.handshakeConcurrency() < 1 || s.handshakeConcurrency() > 8192
                || s.metadataDialSeconds() < 1 || s.metadataDialSeconds() > 60
                || s.metadataPieceSeconds() < 1 || s.metadataPieceSeconds() > 120
                || s.metadataTotalSeconds() < 5 || s.metadataTotalSeconds() > 600
                || s.trackerTimeoutSeconds() < 1 || s.trackerTimeoutSeconds() > 60
                || s.dhtAnnounceSeconds() < 5 || s.dhtAnnounceSeconds() > 300
                || s.handshakeTimeoutSeconds() < 1 || s.handshakeTimeoutSeconds() > 60)
            throw invalid();
        for (String tracker : s.trackers()) validateUrl(tracker, true);
        var tokens = new HashMap<String, String>();
        settings().nodes().forEach(n -> tokens.put(n.url(), n.token()));
        var nodes = new ArrayList<Node>();
        var seen = new HashSet<String>();
        for (Node node : s.nodes()) {
            if (node == null) throw invalid();
            validateUrl(node.url(), false);
            String token = node.token() == null || node.token().isBlank() ? tokens.get(node.url()) : node.token();
            if (!seen.add(node.url()) || token == null || !token.matches("[!-~]{16,256}")) throw invalid();
            nodes.add(new Node(node.url(), token));
        }
        String value = JSON.writeValueAsString(new BtExtensionSettings(s.visible(), s.enabled(), s.catalog(), s.fillName(), s.minutes(),
                s.seconds(), s.trackers(), nodes,
                s.metadataWorkers(), s.metadataQueue(), s.announceConcurrency(), s.announceQueue(),
                s.observedQueue(), s.dhtPeers(), s.trackerPeers(), s.handshakeConcurrency(),
                s.metadataDialSeconds(), s.metadataPieceSeconds(), s.metadataTotalSeconds(),
                s.trackerTimeoutSeconds(), s.dhtAnnounceSeconds(), s.handshakeTimeoutSeconds()));
        config.updateSensitive(KEY, value, operator);
        nextPoll = 0;
    }

    private static void validateUrl(String value, boolean tracker) throws BusinessException {
        if (value == null || value.length() > 512) throw invalid();
        try {
            URI uri = URI.create(value);
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null
                    || uri.getQuery() != null || uri.getPort() > 65535 || uri.getPort() == 0) throw invalid();
            if (tracker) {
                if (!Set.of("http", "https", "udp").contains(uri.getScheme())) throw invalid();
            } else if (!uri.getPath().isEmpty() || !Set.of("http", "https").contains(uri.getScheme())) {
                throw invalid();
            }
        } catch (IllegalArgumentException | NullPointerException e) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(HttpStatus.BAD_REQUEST, "Check the node addresses, tokens and intervals.");
    }

    public Trend trend(int days) throws BusinessException {
        if (!Set.of(1, 7, 14, 30).contains(days)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Unsupported statistics window");
        }
        long hour = Instant.now().getEpochSecond() / 3600;
        if (!settings().visible()) return new Trend(false, hour, List.of());
        int width = days == 1 ? 1 : 24;
        long start = (hour / width + 1) * width - days * 24L;
        return cache.compute(days, (key, old) -> old != null && old.end() == hour ? old
                : new Trend(true, hour, queryTrend(start, hour, width)));
    }

    private List<Point> queryTrend(long start, long end, int width) {
        boolean useAggregate = aggregateAvailable();
        try {
            return mapper.trend(start, end, width, useAggregate);
        } catch (Exception exception) {
            if (!useAggregate) {
                throw exception;
            }
            log.warn("BT extension continuous aggregate query failed, falling back to raw bt_extension_samples", exception);
            aggregateAccessible = false;
            aggregateAccessCheckedAt = System.currentTimeMillis();
            return mapper.trend(start, end, width, false);
        }
    }

    private boolean aggregateAvailable() {
        long now = System.currentTimeMillis();
        Boolean cached = aggregateAccessible;
        if (cached != null && now - aggregateAccessCheckedAt < AGGREGATE_ACCESS_CACHE_MILLIS) {
            return cached;
        }
        try {
            boolean available = Boolean.TRUE.equals(mapper.aggregateAvailable());
            aggregateAccessible = available;
            aggregateAccessCheckedAt = now;
            return available;
        } catch (Exception exception) {
            log.warn("Unable to check bt_extension_hourly_agg availability: {}", exception.getMessage());
            aggregateAccessible = false;
            aggregateAccessCheckedAt = now;
            return false;
        }
    }

    @Scheduled(cron = "15 * * * * *")
    @MonitoredScheduledTask(id = "bt-extensions", group = TaskGroup.STATISTICS,
            nameKey = "admin.tasks.items.bt-extensions.name",
            descriptionKey = "admin.tasks.items.bt-extensions.description", expression = "15 * * * * *")
    public void refresh() {
        var s = settings();
        long minute = Instant.now().getEpochSecond() / 60;
        long hour = minute / 60;
        boolean manual = MonitoredTaskOutcome.isManual();
        boolean poll = !s.nodes().isEmpty() && (manual || minute >= nextPoll);
        boolean rollup = s.visible() && (manual || minute >= nextRollup);
        if (!poll && !rollup) {
            MonitoredTaskOutcome.skipped("No update due");
            return;
        }
        try {
            if (poll) {
                byte[] policy = policyPayload(s);
                for (Node node : s.nodes()) {
                    try {
                        pull(node, policy, hour);
                        if (s.catalog()) importer.download(node);
                    } catch (Exception e) {
                        log.warn("BTN-BNSP node {} failed ({})", s.nodes().indexOf(node) + 1, e.getClass().getSimpleName());
                        MonitoredTaskOutcome.failure("BTN-BNSP collection failed");
                    }
                }
                nextPoll = minute + s.minutes();
            }
            if (rollup) {
                mapper.collect(hour);
                mapper.collect(hour - 1);
                mapper.missing(hour).forEach(mapper::collect);
                nextRollup = minute + 10;
            }
            mapper.expire(hour - 720);
        } finally {
            cache.clear();
        }
    }

    private static byte[] policyPayload(BtExtensionSettings s) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("enabled", s.enabled());
        payload.put("seconds", s.seconds());
        payload.put("trackers", s.trackers());
        payload.put("metadataWorkers", s.metadataWorkers());
        payload.put("metadataQueue", s.metadataQueue());
        payload.put("announceConcurrency", s.announceConcurrency());
        payload.put("announceQueue", s.announceQueue());
        payload.put("observedQueue", s.observedQueue());
        payload.put("dhtPeers", s.dhtPeers());
        payload.put("trackerPeers", s.trackerPeers());
        payload.put("handshakeConcurrency", s.handshakeConcurrency());
        payload.put("metadataDialSeconds", s.metadataDialSeconds());
        payload.put("metadataPieceSeconds", s.metadataPieceSeconds());
        payload.put("metadataTotalSeconds", s.metadataTotalSeconds());
        payload.put("trackerTimeoutSeconds", s.trackerTimeoutSeconds());
        payload.put("dhtAnnounceSeconds", s.dhtAnnounceSeconds());
        payload.put("handshakeTimeoutSeconds", s.handshakeTimeoutSeconds());
        return JSON.writeValueAsBytes(payload);
    }

    public void pushPolicy() throws BusinessException {
        var s = settings();
        if (s.nodes().isEmpty()) return;
        long hour = Instant.now().getEpochSecond() / 3600;
        byte[] policy = policyPayload(s);
        var errors = new ArrayList<String>();
        for (Node node : s.nodes()) {
            try {
                pull(node, policy, hour);
            } catch (Exception e) {
                String detail = e.getMessage() != null && !e.getMessage().isBlank()
                        ? e.getClass().getSimpleName() + ": " + e.getMessage()
                        : e.getClass().getSimpleName();
                log.warn("BTN-BNSP node {} push failed ({})", node.url(), detail);
                errors.add(node.url() + " (" + detail + ")");
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY,
                    "配置已保存，但节点下发失败: " + String.join("; ", errors));
        }
        nextPoll = Instant.now().getEpochSecond() / 60 + s.minutes();
    }

    private record Batch(String id, long hour, Map<String, Long> counts) {}

    void pull(Node node, byte[] policy, long hour) throws IOException {
        byte[] body = post(node, "snapshot", policy);
        if (body.length == 0) return;
        Batch batch = JSON.readValue(body, Batch.class);
        if (batch.id() == null || !batch.id().matches("[a-f0-9]{32}") || batch.hour() > hour + 1
                || batch.hour() < 0 || batch.counts() == null || batch.counts().size() > 512
                || batch.counts().entrySet().stream().anyMatch(e -> !e.getKey().matches("[a-zA-Z0-9_.+-]{1,64}")
                || e.getValue() == null || e.getValue() < 1 || e.getValue() > Integer.MAX_VALUE))
            throw new IOException("Invalid observations");
        if (batch.counts().isEmpty()) return;
        var items = batch.counts().entrySet().stream()
                .map(e -> new BtExtensionMapper.ExtensionCount(e.getKey(), e.getValue()))
                .toList();
        mapper.receive(batch.hour(), batch.id(), items);
    }

    static HttpURLConnection connect(Node node, String path, byte[] body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(node.url() + "/v1/" + path).toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(5000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Authorization", "Bearer " + node.token());
            connection.setRequestProperty("Content-Type", "application/json");
            if ("catalog".equals(path)) connection.setRequestProperty("Accept-Encoding", "gzip");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            try (var out = connection.getOutputStream()) {
                out.write(body);
            }
            return connection;
        } catch (IOException e) {
            connection.disconnect();
            throw e;
        }
    }

    private static byte[] post(Node node, String path, byte[] body) throws IOException {
        HttpURLConnection connection = connect(node, path, body);
        try {
            int status = connection.getResponseCode();
            if (status == 204) return new byte[0];
            if (status != 200) throw new IOException("HTTP " + status);
            try (var in = connection.getInputStream()) {
                byte[] result = in.readNBytes(65537);
                if (result.length > 65536) throw new IOException("Response too large");
                return result;
            }
        } finally {
            connection.disconnect();
        }
    }
}
