package com.ghostchu.btn.sparkle.service.points;

import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.mq.SparkleMqTopics;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
public class PointAwardBatcher {
    static final String ACTIVE_APP_DAILY_CLAIM_TYPE = "ACTIVE_APP_DAILY";
    private static final long FLUSH_INTERVAL_MS = 5_000L;
    private static final int COMMIT_CHUNK_SIZE = 100;
    private static final Duration CLAIMED_BITMAP_TTL = Duration.ofHours(48);
    private static final long TOUCHED_BUCKET_SECONDS = 120L;
    private static final Duration TOUCHED_BITMAP_TTL = Duration.ofSeconds(150);
    // Cap bitmap offset at 16M (max 2 MB per bitmap) to guarantee bounded Redis memory
    private static final long MAX_BITMAP_OFFSET = 16_777_216L;

    private final PointsService pointsService;
    private final BtnRuntimeConfigService btnConfigService;
    @Nullable
    private final RedisTemplate<String, String> stringStringRedisTemplate;
    @Autowired(required = false)
    @Nullable
    private SparkleMqService mqService;

    public record ContributionPayload(PointCategory category, long points, long itemCount, long rawValue) {
    }

    public record PointAwardMessage(
            long userId,
            String eventType,
            java.time.OffsetDateTime occurredAt,
            List<ContributionPayload> contributions,
            List<PointAwardBucket.Claim> claims,
            List<Long> appIds
    ) {
        static PointAwardMessage from(PointAwardBucket bucket) {
            List<ContributionPayload> contribs = bucket.getContributions().entrySet().stream()
                    .map(e -> new ContributionPayload(
                            e.getKey(),
                            e.getValue().getPoints(),
                            e.getValue().getItemCount(),
                            e.getValue().getRawValue()
                    ))
                    .toList();
            return new PointAwardMessage(
                    bucket.getUserId(),
                    bucket.getEventType(),
                    bucket.getOccurredAt(),
                    contribs,
                    List.copyOf(bucket.getClaims()),
                    List.copyOf(bucket.getAppActivities().keySet())
            );
        }

        PointAwardBucket toBucket() {
            PointAwardBucket b = new PointAwardBucket(userId, eventType, occurredAt);
            if (contributions != null) {
                for (ContributionPayload c : contributions) {
                    b.addContribution(c.category(), c.points(), c.itemCount(), c.rawValue());
                }
            }
            if (claims != null) {
                for (PointAwardBucket.Claim claim : claims) {
                    b.addClaim(claim.claimType(), claim.reference(), claim.category(), claim.points());
                }
            }
            if (appIds != null) {
                for (Long appId : appIds) {
                    b.addAppActivity(appId);
                }
            }
            return b;
        }
    }

    private final AtomicReference<ConcurrentHashMap<BatchKey, PointAwardBucket>> pendingBuckets =
            new AtomicReference<>(new ConcurrentHashMap<>());

    @Autowired
    public PointAwardBatcher(
            PointsService pointsService,
            BtnRuntimeConfigService btnConfigService,
            @Autowired(required = false) @Qualifier("stringStringRedisTemplate")
            @Nullable RedisTemplate<String, String> stringStringRedisTemplate
    ) {
        this.pointsService = pointsService;
        this.btnConfigService = btnConfigService;
        this.stringStringRedisTemplate = stringStringRedisTemplate;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startMqConsumer() {
        if (mqService == null || !mqService.isRocketMqEnabled()) {
            return;
        }
        mqService.subscribe(
                mqService.topic(SparkleMqTopics.BTN_POINTS_AWARD),
                mqService.consumerGroup(SparkleMqTopics.BTN_POINTS_AWARD),
                "*",
                2,
                8,
                this::consumePointAward
        );
    }

    public void enqueue(@Nullable PointAwardBucket bucket) {
        if (bucket == null || !bucket.hasWork()) {
            return;
        }
        if (mqService != null && mqService.isRocketMqEnabled()) {
            mqService.sendJsonAsync(
                    mqService.topic(SparkleMqTopics.BTN_POINTS_AWARD),
                    bucket.getEventType(),
                    String.valueOf(bucket.getUserId()),
                    PointAwardMessage.from(bucket)
            );
            return;
        }
        enqueueLocal(bucket);
    }

    private void enqueueLocal(PointAwardBucket bucket) {
        LocalDate pointDay = bucket.getOccurredAt()
                .atZoneSameInstant(resolveZoneId())
                .toLocalDate();
        BatchKey key = new BatchKey(bucket.getUserId(), bucket.getEventType(), pointDay);
        pendingBuckets.get().compute(key, (ignored, existing) -> mergeBucket(existing, bucket));
    }

    private void consumePointAward(MqMessage message) {
        if (mqService == null) {
            return;
        }
        PointAwardMessage payload = mqService.deserializeJson(message, PointAwardMessage.class);
        PointAwardBucket bucket = payload.toBucket();
        if (!bucket.hasWork()) {
            return;
        }
        LocalDate pointDay = bucket.getOccurredAt()
                .atZoneSameInstant(resolveZoneId())
                .toLocalDate();
        BatchKey key = new BatchKey(bucket.getUserId(), bucket.getEventType(), pointDay);
        processSnapshot(Map.of(key, bucket), true);
    }

    @Scheduled(fixedDelay = FLUSH_INTERVAL_MS, initialDelay = FLUSH_INTERVAL_MS)
    @MonitoredScheduledTask(
            id = "points-award-flush",
            group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.points-award-flush.name",
            descriptionKey = "admin.tasks.items.points-award-flush.description",
            scheduleType = TaskScheduleType.FIXED_DELAY,
            intervalMillis = FLUSH_INTERVAL_MS,
            initialDelayMillis = FLUSH_INTERVAL_MS
    )
    public void flush() {
        ConcurrentHashMap<BatchKey, PointAwardBucket> snapshot =
                pendingBuckets.getAndSet(new ConcurrentHashMap<>());
        if (snapshot.isEmpty()) {
            MonitoredTaskOutcome.skipped("No pending point award buckets");
            return;
        }
        processSnapshot(snapshot, false);
    }

    private void processSnapshot(Map<BatchKey, PointAwardBucket> snapshot, boolean propagateFailure) {

        // 1. Collect ACTIVE_APP_DAILY (day, appId) pairs and appActivities for compact Redis bitmap checks
        Map<String, Set<Long>> dailyClaimAppIdsByDay = new HashMap<>();
        Set<Long> allAppIds = new LinkedHashSet<>();
        for (Map.Entry<BatchKey, PointAwardBucket> entry : snapshot.entrySet()) {
            PointAwardBucket bucket = entry.getValue();
            for (PointAwardBucket.Claim claim : bucket.getClaims()) {
                if (ACTIVE_APP_DAILY_CLAIM_TYPE.equals(claim.claimType())) {
                    DailyAppClaim parsed = parseDailyAppClaim(claim.reference());
                    if (parsed != null && isBitmapEligible(parsed.appId())) {
                        dailyClaimAppIdsByDay.computeIfAbsent(parsed.day(), ignored -> new LinkedHashSet<>())
                                .add(parsed.appId());
                    }
                }
            }
            for (Long appId : bucket.getAppActivities().keySet()) {
                if (isBitmapEligible(appId)) {
                    allAppIds.add(appId);
                }
            }
        }

        String touchedBucketKey = currentTouchedBucketKey();
        Set<String> alreadyClaimedRefs = fetchAlreadyClaimedRefs(dailyClaimAppIdsByDay);
        Set<Long> recentlyTouchedAppIds = fetchRecentlyTouchedAppIds(touchedBucketKey, allAppIds);

        // 2. Filter each bucket and track which claims/appIds will be submitted to DB
        List<FilteredSubmission> submissions = new ArrayList<>(snapshot.size());
        for (Map.Entry<BatchKey, PointAwardBucket> entry : snapshot.entrySet()) {
            PointAwardBucket source = entry.getValue();
            PointAwardBucket filtered = new PointAwardBucket(
                    source.getUserId(),
                    source.getEventType(),
                    source.getOccurredAt()
            );
            for (Map.Entry<PointCategory, PointAwardBucket.Contribution> c : source.getContributions().entrySet()) {
                PointAwardBucket.Contribution val = c.getValue();
                filtered.addContribution(c.getKey(), val.getPoints(), val.getItemCount(), val.getRawValue());
            }
            Map<String, Set<Long>> submittedClaimsByDay = new HashMap<>();
            for (PointAwardBucket.Claim claim : source.getClaims()) {
                if (ACTIVE_APP_DAILY_CLAIM_TYPE.equals(claim.claimType())) {
                    if (alreadyClaimedRefs.contains(claim.reference())) {
                        continue;
                    }
                    DailyAppClaim parsed = parseDailyAppClaim(claim.reference());
                    if (parsed != null && isBitmapEligible(parsed.appId())) {
                        submittedClaimsByDay.computeIfAbsent(parsed.day(), ignored -> new LinkedHashSet<>())
                                .add(parsed.appId());
                    }
                }
                filtered.addClaim(claim.claimType(), claim.reference(), claim.category(), claim.points());
            }
            Set<Long> submittedAppIds = new LinkedHashSet<>();
            for (Long appId : source.getAppActivities().keySet()) {
                if (recentlyTouchedAppIds.contains(appId)) {
                    continue;
                }
                filtered.addAppActivity(appId);
                if (isBitmapEligible(appId)) {
                    submittedAppIds.add(appId);
                }
            }
            if (filtered.hasWork()) {
                submissions.add(new FilteredSubmission(filtered, submittedClaimsByDay, submittedAppIds));
            }
        }

        if (submissions.isEmpty()) {
            return;
        }

        // 3. Commit in deterministic userId-ascending chunks; only set Redis bits AFTER DB commit succeeds
        submissions.sort(Comparator.comparingLong(s -> s.bucket().getUserId()));
        int chunkSize = commitChunkSize();
        for (int i = 0; i < submissions.size(); i += chunkSize) {
            List<FilteredSubmission> chunk = submissions.subList(i, Math.min(i + chunkSize, submissions.size()));
            List<PointAwardBucket> buckets = chunk.stream().map(FilteredSubmission::bucket).toList();
            try {
                pointsService.commitAll(buckets);
                markCommittedInRedis(chunk, touchedBucketKey);
            } catch (Exception e) {
                log.error("Failed to commit batch of {} point award buckets", buckets.size(), e);
                if (propagateFailure) {
                    throw new IllegalStateException("Failed to commit point award bucket via MQ", e);
                }
            }
        }
    }

    @PreDestroy
    public void flushOnShutdown() {
        flush();
    }

    private Set<String> fetchAlreadyClaimedRefs(Map<String, Set<Long>> appIdsByDay) {
        if (stringStringRedisTemplate == null || appIdsByDay.isEmpty()) {
            return Set.of();
        }
        String prefix = RedisKeyConstant.POINTS_CLAIMED_DAY_PREFIX.getKey();
        List<DailyAppClaim> queries = new ArrayList<>();
        for (Map.Entry<String, Set<Long>> entry : appIdsByDay.entrySet()) {
            for (Long appId : entry.getValue()) {
                queries.add(new DailyAppClaim(entry.getKey(), appId));
            }
        }
        if (queries.isEmpty()) {
            return Set.of();
        }
        try {
            List<Object> results = stringStringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                for (DailyAppClaim q : queries) {
                    byte[] keyBytes = (prefix + q.day()).getBytes(StandardCharsets.UTF_8);
                    connection.stringCommands().getBit(keyBytes, q.appId());
                }
                return null;
            });
            if (results == null || results.size() < queries.size()) {
                return Set.of();
            }
            Set<String> claimed = new HashSet<>();
            for (int i = 0; i < queries.size(); i++) {
                if (Boolean.TRUE.equals(results.get(i))) {
                    DailyAppClaim q = queries.get(i);
                    claimed.add(q.day() + ":" + q.appId());
                }
            }
            return claimed;
        } catch (Exception e) {
            log.debug("Failed to batch-check claimed point bitmap in Redis, falling back to DB", e);
            return Set.of();
        }
    }

    private Set<Long> fetchRecentlyTouchedAppIds(String bucketKey, Set<Long> appIds) {
        if (stringStringRedisTemplate == null || appIds.isEmpty()) {
            return Set.of();
        }
        List<Long> orderedIds = new ArrayList<>(appIds);
        byte[] keyBytes = bucketKey.getBytes(StandardCharsets.UTF_8);
        try {
            List<Object> results = stringStringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                for (Long id : orderedIds) {
                    connection.stringCommands().getBit(keyBytes, id);
                }
                return null;
            });
            if (results == null || results.size() < orderedIds.size()) {
                return Set.of();
            }
            Set<Long> touched = new HashSet<>();
            for (int i = 0; i < orderedIds.size(); i++) {
                if (Boolean.TRUE.equals(results.get(i))) {
                    touched.add(orderedIds.get(i));
                }
            }
            return touched;
        } catch (Exception e) {
            log.debug("Failed to batch-check touched appId bitmap in Redis, falling back to DB", e);
            return Set.of();
        }
    }

    private void markCommittedInRedis(List<FilteredSubmission> committedChunk, String touchedBucketKey) {
        if (stringStringRedisTemplate == null || committedChunk.isEmpty()) {
            return;
        }
        Map<String, Set<Long>> claimsByDay = new HashMap<>();
        Set<Long> touchedAppIds = new LinkedHashSet<>();
        for (FilteredSubmission submission : committedChunk) {
            for (Map.Entry<String, Set<Long>> entry : submission.submittedClaimsByDay().entrySet()) {
                claimsByDay.computeIfAbsent(entry.getKey(), ignored -> new LinkedHashSet<>()).addAll(entry.getValue());
            }
            touchedAppIds.addAll(submission.submittedAppIds());
        }
        if (claimsByDay.isEmpty() && touchedAppIds.isEmpty()) {
            return;
        }
        String claimPrefix = RedisKeyConstant.POINTS_CLAIMED_DAY_PREFIX.getKey();
        long claimTtlSec = dailyClaimBitmapTtlSeconds();
        long touchedTtlSec = appTouchBucketSeconds() + 30L;
        byte[] touchedKeyBytes = touchedBucketKey.getBytes(StandardCharsets.UTF_8);

        try {
            stringStringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                for (Map.Entry<String, Set<Long>> entry : claimsByDay.entrySet()) {
                    byte[] keyBytes = (claimPrefix + entry.getKey()).getBytes(StandardCharsets.UTF_8);
                    for (Long appId : entry.getValue()) {
                        connection.stringCommands().setBit(keyBytes, appId, true);
                    }
                    connection.keyCommands().expire(keyBytes, claimTtlSec);
                }
                if (!touchedAppIds.isEmpty()) {
                    for (Long appId : touchedAppIds) {
                        connection.stringCommands().setBit(touchedKeyBytes, appId, true);
                    }
                    connection.keyCommands().expire(touchedKeyBytes, touchedTtlSec);
                }
                return null;
            });
        } catch (Exception e) {
            log.debug("Failed to update Redis points bitmap cache after commit", e);
        }
    }

    private String currentTouchedBucketKey() {
        return RedisKeyConstant.POINTS_TOUCHED_APP_PREFIX.getKey()
                + (Instant.now().getEpochSecond() / appTouchBucketSeconds());
    }

    private int commitChunkSize() {
        if (btnConfigService == null) return COMMIT_CHUNK_SIZE;
        long v = btnConfigService.longValue("points", "batchCommitChunkSize");
        return v > 0 ? (int) Math.min(v, 1_000L) : COMMIT_CHUNK_SIZE;
    }

    private long dailyClaimBitmapTtlSeconds() {
        if (btnConfigService == null) return CLAIMED_BITMAP_TTL.toSeconds();
        long hours = btnConfigService.longValue("points", "dailyClaimBitmapTtlHours");
        return hours > 0 ? Duration.ofHours(hours).toSeconds() : CLAIMED_BITMAP_TTL.toSeconds();
    }

    private long appTouchBucketSeconds() {
        if (btnConfigService == null) return TOUCHED_BUCKET_SECONDS;
        long v = btnConfigService.longValue("points", "appTouchBucketSeconds");
        return v > 0 ? v : TOUCHED_BUCKET_SECONDS;
    }

    private static boolean isBitmapEligible(@Nullable Long appId) {
        return appId != null && appId >= 0 && appId <= MAX_BITMAP_OFFSET;
    }

    private static @Nullable DailyAppClaim parseDailyAppClaim(@Nullable String reference) {
        if (reference == null) {
            return null;
        }
        int sep = reference.indexOf(':');
        if (sep <= 0 || sep >= reference.length() - 1) {
            return null;
        }
        try {
            long appId = Long.parseLong(reference, sep + 1, reference.length(), 10);
            return new DailyAppClaim(reference.substring(0, sep), appId);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static PointAwardBucket mergeBucket(@Nullable PointAwardBucket existing, PointAwardBucket incoming) {
        if (existing == null) {
            return incoming;
        }
        for (Map.Entry<PointCategory, PointAwardBucket.Contribution> entry : incoming.getContributions().entrySet()) {
            PointAwardBucket.Contribution c = entry.getValue();
            existing.addContribution(entry.getKey(), c.getPoints(), c.getItemCount(), c.getRawValue());
        }
        for (PointAwardBucket.Claim claim : incoming.getClaims()) {
            existing.addClaim(claim.claimType(), claim.reference(), claim.category(), claim.points());
        }
        for (Long appId : incoming.getAppActivities().keySet()) {
            existing.addAppActivity(appId);
        }
        return existing;
    }

    private ZoneId resolveZoneId() {
        try {
            String tz = btnConfigService != null ? btnConfigService.text("points", "timeZone") : null;
            if (tz != null && !tz.isBlank()) {
                return ZoneId.of(tz);
            }
        } catch (Exception ignored) {
        }
        return ZoneOffset.UTC;
    }

    private record BatchKey(long userId, String eventType, LocalDate pointDay) {
    }

    private record DailyAppClaim(String day, long appId) {
    }

    private record FilteredSubmission(
            PointAwardBucket bucket,
            Map<String, Set<Long>> submittedClaimsByDay,
            Set<Long> submittedAppIds
    ) {
    }
}
