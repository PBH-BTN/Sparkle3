package com.ghostchu.btn.sparkle.service.points;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.mapper.PointsMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class PointsService {
    private final PointsMapper pointsMapper;
    private final ObjectMapper objectMapper;
    private final PointAwardContext context;
    private final PointToggleService pointToggleService;
    private final PointRulesService pointRulesService;
    private final BtnRuntimeConfigService btnConfigService;
    private volatile CachedZoneId cachedZoneId;

    private ZoneId pointTimeZone() {
        String text = btnConfigService.text("points", "timeZone");
        CachedZoneId cached = cachedZoneId;
        if (cached != null && text.equals(cached.zoneIdText())) {
            return cached.zoneId();
        }
        ZoneId resolved = ZoneId.of(text);
        cachedZoneId = new CachedZoneId(text, resolved);
        return resolved;
    }

    public LocalDate currentPointDay() {
        return LocalDate.now(pointTimeZone());
    }

    public void recordAppActivity(long userId, long userappId) {
        if (pointToggleService.isEnabled(PointCategory.APP_ONLINE)) {
            context.touchApp(userId, userappId);
        }
        if (pointToggleService.isEnabled(PointCategory.ACTIVE_APP)) {
            context.claim(
                    userId,
                    "ACTIVE_APP_DAILY",
                    currentPointDay() + ":" + userappId,
                    PointCategory.ACTIVE_APP,
                    pointRulesService.points(PointCategory.ACTIVE_APP)
            );
        }
    }

    @Transactional
    public void awardDailyLogin(long userId) {
        if (!pointToggleService.isEnabled(PointCategory.LOGIN)) {
            return;
        }
        PointAwardBucket bucket = new PointAwardBucket(
                userId,
                "DAILY_LOGIN",
                OffsetDateTime.now(ZoneOffset.UTC)
        );
        bucket.addClaim(
                "DAILY_LOGIN",
                currentPointDay().toString(),
                PointCategory.LOGIN,
                pointRulesService.points(PointCategory.LOGIN)
        );
        commit(bucket);
    }

    @Transactional
    public void commit(PointAwardBucket bucket) {
        LedgerEntry entry = applyAwards(bucket);
        if (entry != null) {
            insertLedger(entry);
        }
    }

    @Transactional
    public void commitAll(List<PointAwardBucket> buckets) {
        // Creating a ledger chunk can block other writers. Acquire all point row
        // locks before any ledger insert, so those writers can release their locks.
        var entries = buckets.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingLong(PointAwardBucket::getUserId))
                .map(this::applyAwards)
                .filter(Objects::nonNull)
                .toList();
        entries.stream()
                .sorted(Comparator.comparing(entry -> entry.bucket().getOccurredAt().toInstant()))
                .forEachOrdered(this::insertLedger);
    }

    private LedgerEntry applyAwards(PointAwardBucket bucket) {
        if (bucket == null || !bucket.hasWork()) {
            return null;
        }

        OffsetDateTime occurredAt = bucket.getOccurredAt();
        LocalDate pointDay = occurredAt.atZoneSameInstant(pointTimeZone()).toLocalDate();

        for (Long userappId : bucket.getAppActivities().keySet().stream().sorted().toList()) {
            long onlineHours = pointsMapper.touchAppActivity(
                    userappId,
                    bucket.getUserId(),
                    occurredAt,
                    pointRulesService.onlineGapMinutes()
            );
            if (onlineHours > 0) {
                bucket.addContribution(
                        PointCategory.APP_ONLINE,
                        safeMultiply(
                                onlineHours,
                                pointRulesService.points(PointCategory.APP_ONLINE)
                        ),
                        onlineHours,
                        onlineHours
                );
            }
        }

        if (!bucket.getClaims().isEmpty()) {
            for (ClaimResult claim : claimAwards(bucket.getUserId(), bucket.getClaims())) {
                PointCategory category = parseCategory(claim.category());
                if (category != null) {
                    bucket.addContribution(category, claim.points(), 1, 0);
                }
            }
        }

        if (bucket.getContributions().isEmpty()) {
            return null;
        }

        Map<PointCategory, Long> awarded = applyDailyCategories(
                bucket.getUserId(),
                pointDay,
                bucket.getContributions()
        );
        long fixedPoints = 0;
        long dynamicPoints = 0;
        List<Map<String, Object>> breakdown = new ArrayList<>();

        for (Map.Entry<PointCategory, PointAwardBucket.Contribution> entry
                : bucket.getContributions().entrySet()) {
            PointCategory category = entry.getKey();
            PointAwardBucket.Contribution requested = entry.getValue();
            long categoryAwarded = awarded.getOrDefault(category, 0L);
            if (categoryAwarded <= 0) {
                continue;
            }
            switch (category.getComponent()) {
                case FIXED -> fixedPoints = safeAdd(fixedPoints, categoryAwarded);
                case DYNAMIC -> dynamicPoints = safeAdd(dynamicPoints, categoryAwarded);
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("category", category.name());
            item.put("component", category.getComponent().name());
            item.put("requestedPoints", requested.getPoints());
            item.put("awardedPoints", categoryAwarded);
            item.put("itemCount", requested.getItemCount());
            item.put("rawValue", requested.getRawValue());
            breakdown.add(item);
        }

        long total = safeAdd(fixedPoints, dynamicPoints);
        if (total <= 0) {
            return null;
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("breakdown", breakdown);
        details.put("requestedTotal", bucket.getContributions().values().stream()
                .mapToLong(PointAwardBucket.Contribution::getPoints)
                .reduce(0L, PointsService::safeAdd));

        int updated = pointsMapper.addBalance(bucket.getUserId(), total);
        if (updated != 1) {
            throw new IllegalStateException("Unable to update user point balance");
        }

        return new LedgerEntry(bucket, total, fixedPoints, dynamicPoints, toJson(details));
    }

    private void insertLedger(LedgerEntry entry) {
        var bucket = entry.bucket();
        pointsMapper.insertLedger(
                bucket.getUserId(),
                bucket.getEventId(),
                bucket.getOccurredAt(),
                bucket.getEventType(),
                entry.points(),
                entry.fixedPoints(),
                entry.dynamicPoints(),
                0,
                entry.details()
        );
    }

    @Transactional
    public long adjustByAdmin(
            long userId,
            long operatorId,
            long delta,
            String reason
    ) throws BusinessException {
        if (delta == 0) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "Point adjustment must not be zero"
            );
        }
        String normalizedReason = reason == null ? "" : reason.trim();
        if (normalizedReason.isBlank() || normalizedReason.length() > 500) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "A reason between 1 and 500 characters is required"
            );
        }

        Long adjustedBalance = pointsMapper.adjustBalance(userId, delta);
        if (adjustedBalance == null) {
            if (pointsMapper.balance(userId) == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "User not found");
            }
            throw new BusinessException(HttpStatus.BAD_REQUEST, delta < 0
                    ? "The deduction exceeds the current point balance"
                    : "Point balance would exceed the supported long range");
        }
        long balanceAfter = adjustedBalance;
        long balanceBefore = Math.subtractExact(balanceAfter, delta);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("reason", normalizedReason);
        details.put("operatorId", operatorId);
        details.put("deltaPoints", delta);
        details.put("balanceBefore", balanceBefore);
        details.put("balanceAfter", balanceAfter);
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC);
        pointsMapper.insertLedger(
                userId,
                java.util.UUID.randomUUID(),
                occurredAt,
                "ADMIN_ADJUSTMENT",
                delta,
                0,
                0,
                delta,
                toJson(details)
        );
        return balanceAfter;
    }

    @Transactional
    public long spend(long userId, long bytes, String event, java.util.UUID requestId) {
        if (bytes <= 0 || !event.matches("[a-z0-9_-]+[.][a-z0-9_-]{1,24}") || event.length() > 40) {
            throw new IllegalArgumentException();
        }
        Long after = pointsMapper.adjustBalance(userId, -bytes);
        if (after == null) throw new org.springframework.web.server.ResponseStatusException(HttpStatus.CONFLICT);
        pointsMapper.insertLedger(userId, requestId, OffsetDateTime.now(ZoneOffset.UTC),
                event, -bytes, 0, 0, -bytes, "{}");
        return after;
    }

    private List<ClaimResult> claimAwards(
            long userId,
            List<PointAwardBucket.Claim> claims
    ) {
        var orderedClaims = claims.stream()
                .sorted(Comparator.comparing(PointAwardBucket.Claim::claimType)
                        .thenComparing(PointAwardBucket.Claim::reference));
        List<Map<String, Object>> payload = orderedClaims.map(claim -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("claimType", claim.claimType());
            item.put("reference", claim.reference());
            item.put("category", claim.category().name());
            item.put("points", claim.points());
            return item;
        }).toList();
        return pointsMapper.claimAwards(userId, toJson(payload)).stream()
                .map(row -> new ClaimResult(
                        String.valueOf(row.get("category")),
                        ((Number) row.get("points")).longValue()
                ))
                .toList();
    }

    private Map<PointCategory, Long> applyDailyCategories(
            long userId,
            LocalDate pointDay,
            Map<PointCategory, PointAwardBucket.Contribution> contributions
    ) {
        List<Map<String, Object>> payload = new ArrayList<>();
        contributions.entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getKey().name()))
                .forEach(entry -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("category", entry.getKey().name());
                    item.put("points", entry.getValue().getPoints());
                    item.put("cap", pointRulesService.dailyCap(entry.getKey()));
                    payload.add(item);
                });

        Map<PointCategory, Long> result = new EnumMap<>(PointCategory.class);
        pointsMapper.applyDailyCategories(userId, pointDay, toJson(payload))
                .forEach(row -> {
                    PointCategory category = parseCategory(
                            String.valueOf(row.get("category"))
                    );
                    if (category != null) {
                        result.put(
                                category,
                                ((Number) row.get("awarded")).longValue()
                        );
                    }
                });
        return result;
    }

    private PointCategory parseCategory(String value) {
        try {
            return PointCategory.valueOf(value);
        } catch (IllegalArgumentException exception) {
            log.warn("Ignoring unknown point category {}", value);
            return null;
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Unable to serialize points payload", exception);
        }
    }

    private static long safeAdd(long first, long second) {
        if (second <= 0) {
            return first;
        }
        return first > Long.MAX_VALUE - second ? Long.MAX_VALUE : first + second;
    }

    private static long safeMultiply(long first, long second) {
        if (first <= 0 || second <= 0) {
            return 0;
        }
        return first > Long.MAX_VALUE / second
                ? Long.MAX_VALUE
                : first * second;
    }

    private record CachedZoneId(String zoneIdText, ZoneId zoneId) {
    }

    private record ClaimResult(String category, long points) {
    }

    private record LedgerEntry(
            PointAwardBucket bucket,
            long points,
            long fixedPoints,
            long dynamicPoints,
            String details
    ) {
    }
}
