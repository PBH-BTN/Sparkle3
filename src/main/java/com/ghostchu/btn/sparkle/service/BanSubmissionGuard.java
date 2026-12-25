package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanSubmissionModels.AppRank;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanSubmissionModels.Event;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnBan;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.BlockedTarget;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.EventQuery;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.Fingerprint;
import com.ghostchu.btn.sparkle.mapper.BanSubmissionGuardMapper.Target;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.retention.BatchDeleteExecutor;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.google.common.collect.Lists;
import com.google.common.hash.Funnel;
import com.google.common.hash.Hashing;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class BanSubmissionGuard {
    static final int REPLAY_WINDOW_DAYS = 7;
    private static final int BATCH_SIZE = 500;
    private static final String CLEANUP_CRON = "0 */10 * * * *";
    private static final String SECTION = "syncBanHistory";
    private static final Funnel<String> TEXT = (value, sink) -> {
        if (value == null) {
            sink.putInt(-1);
        } else {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            sink.putInt(bytes.length).putBytes(bytes);
        }
    };

    private final BanSubmissionGuardMapper mapper;
    private final BtnRuntimeConfigService config;
    private final BatchDeleteExecutor batchDeleteExecutor;

    public BanSubmissionGuard(BanSubmissionGuardMapper mapper, BtnRuntimeConfigService config) {
        this(mapper, config, BatchDeleteExecutor.withDefaults());
    }

    @Autowired
    public BanSubmissionGuard(
            BanSubmissionGuardMapper mapper,
            BtnRuntimeConfigService config,
            BatchDeleteExecutor batchDeleteExecutor
    ) {
        this.mapper = mapper;
        this.config = config;
        this.batchDeleteExecutor = batchDeleteExecutor;
    }

    public record Settings(long windowMillis, long quietMillis, int threshold, int replayWindowDays, boolean suppression) {
        OffsetDateTime quietCutoff(OffsetDateTime now) {
            return now.minus(quietMillis, ChronoUnit.MILLIS);
        }
    }

    private static final class Observation {
        private final Candidate candidate;
        private int latestPort;
        private OffsetDateTime latest;
        private long entries;
        private int activeEntries;
        private long blocked;

        private Observation(Candidate candidate) {
            this.candidate = candidate;
            this.latestPort = candidate.ban().getPeerPort();
        }

        private Target row(String key) {
            return new Target(key, candidate.ip().getHostAddress(), latestPort,
                    truncate(candidate.ban().getModule()), truncate(candidate.ban().getRule()),
                    latest, entries - 1, activeEntries);
        }
    }

    public record Candidate(BtnBan ban, InetAddress ip, OffsetDateTime banAt) {}

    private record Entry(Candidate candidate, String target) {}

    @Transactional(propagation = Propagation.MANDATORY)
    public List<Candidate> filter(long appId, List<Candidate> candidates, OffsetDateTime now, Settings settings) {
        if (candidates.isEmpty()) {
            return List.of();
        }

        var unique = new LinkedHashMap<Fingerprint, Entry>();
        var observations = new HashMap<String, Observation>();
        for (Candidate candidate : candidates) {
            String target = targetHash(candidate);
            observations.computeIfAbsent(target, ignored -> new Observation(candidate)).entries++;
            unique.putIfAbsent(fingerprint(appId, target, candidate.banAt()), new Entry(candidate, target));
        }

        var fingerprints = new ArrayList<>(unique.keySet());
        fingerprints.sort(Comparator.comparing(Fingerprint::day).thenComparing(Fingerprint::hash));
        var inserted = new HashSet<String>();
        for (var batch : Lists.partition(fingerprints, BATCH_SIZE)) {
            inserted.addAll(mapper.insertFingerprints(batch));
        }

        var cutoff = settings.quietCutoff(now);
        var newEntries = new ArrayList<Entry>();
        unique.forEach((fingerprint, entry) -> {
            var observation = observations.get(entry.target());
            if (inserted.contains(fingerprint.hash())) {
                newEntries.add(entry);
                var at = entry.candidate().banAt();
                if (observation.latest == null || at.isAfter(observation.latest)) {
                    observation.latest = at;
                    observation.latestPort = entry.candidate().ban().getPeerPort();
                }
                if (at.isAfter(cutoff)) {
                    observation.activeEntries++;
                }
            }
        });

        var targets = observations.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getValue().row(entry.getKey()))
                .toList();
        var replaySince = replaySince(now, settings.replayWindowDays());
        var allowedQuota = new HashMap<String, Integer>();
        long replays = 0;
        for (var batch : Lists.partition(targets, BATCH_SIZE)) {
            for (var result : mapper.observe(appId, batch, now, replaySince, cutoff,
                    settings.threshold(), settings.suppression())) {
                replays += result.replays();
                if (result.blocked()) {
                    allowedQuota.put(result.target(), Math.max(0, result.allowedBeforeBlock()));
                }
            }
        }

        var activeNewByTarget = new HashMap<String, List<Entry>>();
        for (Entry entry : newEntries) {
            if (allowedQuota.containsKey(entry.target()) && entry.candidate().banAt().isAfter(cutoff)) {
                activeNewByTarget.computeIfAbsent(entry.target(), ignored -> new ArrayList<>()).add(entry);
            }
        }
        var suppressedEntries = Collections.newSetFromMap(new IdentityHashMap<Entry, Boolean>());
        activeNewByTarget.forEach((target, entries) -> {
            entries.sort(Comparator.comparing(entry -> entry.candidate().banAt()));
            int allow = allowedQuota.get(target);
            for (int i = allow; i < entries.size(); i++) {
                suppressedEntries.add(entries.get(i));
                observations.get(target).blocked++;
            }
        });

        var accepted = new ArrayList<Candidate>(newEntries.size() - suppressedEntries.size());
        for (Entry entry : newEntries) {
            if (!suppressedEntries.contains(entry)) {
                accepted.add(entry.candidate());
            }
        }
        var counts = targets.stream()
                .filter(target -> observations.get(target.hash()).blocked > 0)
                .map(target -> new BlockedTarget(target.hash(), observations.get(target.hash()).blocked))
                .toList();
        for (var batch : Lists.partition(counts, BATCH_SIZE)) {
            mapper.recordSuppressed(appId, batch);
        }
        if (replays > 0) {
            mapper.recordReplayBatch(appId, now.withOffsetSameInstant(ZoneOffset.UTC).toLocalDate(), replays);
        }
        return accepted;
    }

    @Transactional(readOnly = true)
    public PageResult<Event> events(int page, int size, Long appId, String kind, String status,
                                    OffsetDateTime since, OffsetDateTime until) {
        int current = Math.max(1, page);
        int limit = Math.clamp(size, 1, 100);
        var settings = settings();
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        var cutoff = replaySince(now, settings.replayWindowDays());
        var from = since == null || since.isBefore(cutoff) ? cutoff : since;
        var query = new EventQuery(appId, kind, status, from, until, settings.threshold(),
                settings.suppression(), settings.quietCutoff(now));
        long total = mapper.countEvents(query);
        long offset = (current - 1L) * limit;
        return new PageResult<>(offset < total ? mapper.listEvents(query, offset, limit) : List.of(),
                current, limit, total, (total + limit - 1) / limit);
    }

    public int clearEvents() {
        var deletedEvents = new AtomicLong();
        batchDeleteExecutor.execute("ban-submission-clear", ctx -> {
            deletedEvents.addAndGet(ctx.deleteUntilExhausted(mapper::clearEventsBatch));
            ctx.deleteUntilExhausted(mapper::clearReplayDaysBatch);
        });
        return Math.toIntExact(Math.min(Integer.MAX_VALUE, deletedEvents.get()));
    }

    public List<AppRank> rankApplications() {
        return mapper.rankApplications(replaySince(OffsetDateTime.now(ZoneOffset.UTC), settings().replayWindowDays()).toLocalDate());
    }

    private static OffsetDateTime replaySince(OffsetDateTime now, int replayWindowDays) {
        return now.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.DAYS)
                .minusDays(Math.max(1, replayWindowDays) - 1L);
    }

    @Scheduled(cron = CLEANUP_CRON)
    @MonitoredScheduledTask(
            id = "ban-submission-cleanup",
            group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.ban-submission-cleanup.name",
            descriptionKey = "admin.tasks.items.ban-submission-cleanup.description",
            expression = CLEANUP_CRON
    )
    public void cleanup() {
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        int replayWindowDays = settings().replayWindowDays();
        var cutoff = replaySince(now, replayWindowDays);
        var chunks = new java.util.ArrayList<String>();
        var result = batchDeleteExecutor.execute("ban-submission-cleanup", ctx -> {
            // Keep one extra UTC day beyond the replay window for fingerprint expiry.
            var dropped = mapper.dropExpiredFingerprints(now.minusDays(Math.max(1, replayWindowDays) + 1L));
            if (dropped != null) {
                chunks.addAll(dropped);
            }
            ctx.deleteUntilExhausted(limit -> mapper.deleteReplayDaysBeforeBatch(cutoff.toLocalDate(), limit));
            ctx.deleteUntilExhausted(limit -> mapper.deleteExpiredTargets(cutoff, limit));
        });
        if (result.alreadyRunning()) {
            MonitoredTaskOutcome.skipped("Ban submission cleanup is already running");
            return;
        }
        if (chunks.isEmpty() && result.totalDeleted() == 0) {
            MonitoredTaskOutcome.skipped("No expired ban submission records");
        }
    }

    public Settings settings() {
        long windowMillis = config.longValue(SECTION, "repeatBanWindowMs");
        if (windowMillis <= 0) {
            windowMillis = config.longValue(SECTION, "interval");
        }
        long quietMillis = config.longValue(SECTION, "repeatBanQuietMs");
        if (quietMillis <= 0) {
            quietMillis = Math.max(3 * windowMillis, 3_600_000L);
        }
        int replayWindowDays = (int) config.longValue(SECTION, "replayWindowDays");
        if (replayWindowDays <= 0) {
            replayWindowDays = REPLAY_WINDOW_DAYS;
        }
        return new Settings(
                windowMillis,
                quietMillis,
                (int) config.longValue(SECTION, "repeatBanWindows"),
                replayWindowDays,
                config.booleanValue(SECTION, "repeatBanSuppression")
        );
    }

    private static String targetHash(Candidate candidate) {
        var ban = candidate.ban();
        return asUuid(Hashing.sha256().newHasher()
                .putObject(candidate.ip().getHostAddress(), TEXT)
                .putObject(ban.getTorrentIdentifier(), TEXT)
                .putObject(ban.getModule(), TEXT)
                .putObject(ban.getRule(), TEXT).hash().asBytes());
    }

    private static Fingerprint fingerprint(long appId, String target, OffsetDateTime at) {
        var instant = at.toInstant();
        String hash = asUuid(Hashing.sha256().newHasher().putLong(appId)
                .putUnencodedChars(target).putLong(instant.getEpochSecond()).putInt(instant.getNano())
                .hash().asBytes());
        return new Fingerprint(at.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.DAYS), hash);
    }

    private static String asUuid(byte[] hash) {
        var bytes = ByteBuffer.wrap(hash);
        return new UUID(bytes.getLong(), bytes.getLong()).toString();
    }

    private static String truncate(String value) {
        if (value == null || value.codePointCount(0, value.length()) <= 128) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, 128));
    }
}
