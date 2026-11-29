package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.LifetimeTrafficVisibility;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.LifetimeTraffic;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.UserCareerMapper;
import com.ghostchu.btn.sparkle.mapper.UserLifetimeTrafficMapper;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserCareerService {
    private static final String DECIMAL_INTEGER = "^-?[0-9]+$";
    private static final String DECIMAL_SECONDS = "^[0-9]+(?:\\.[0-9]+)?$";

    @org.springframework.beans.factory.annotation.Autowired
    private CareerRedisCache cache;
    private final Object[] loadLocks = java.util.stream.IntStream.range(0,64).mapToObj(i -> new Object()).toArray();
    private final UserPublicProfileService profiles;
    private final UserCareerMapper mapper;
    private final UserLifetimeTrafficMapper traffic;

    public CareerView read(long viewer, long uid) throws BusinessException {
        var target = profiles.requireUser(uid);
        if (viewer != uid && profiles.privacySettings(target).lifetimeTrafficVisibility()
                != LifetimeTrafficVisibility.SHOW) return null;
        var snapshot = snapshot(uid);
        var metrics = new LinkedHashMap<>(snapshot.metrics());
        metrics.put("days", Long.toString(Math.max(0, ChronoUnit.DAYS.between(
                target.getRegisterAt().toInstant(), OffsetDateTime.now(ZoneOffset.UTC).toInstant()))));
        return new CareerView(metrics, snapshot.traffic());
    }

    private Snapshot snapshot(long uid) {
        String key = cache == null ? null : cache.snapshotKey(uid);
        var cached = cache == null ? null : cache.get(key,Snapshot.class);
        if (cached != null) return cached;
        synchronized (loadLocks[Long.hashCode(uid) & 63]) {
            cached = cache == null ? null : cache.get(key,Snapshot.class);
            return cached == null ? load(uid,key) : cached;
        }
    }

    private Snapshot load(long uid,String key) {
        Map<String, String> metrics = new LinkedHashMap<>();
        for (var kind : new String[]{"ban", "feature", "swarm", "observation"}) {
            metrics.put(kind, "0");
            metrics.put(kind + "Recent", "0");
        }
        for (var row : mapper.counts(uid)) {
            metrics.put(row.get("kind"), row.get("total"));
            metrics.put(row.get("kind") + "Recent", row.get("recent"));
        }
        var durations = mapper.durations(uid);
        metrics.put("seeding", durations.get("seeding"));
        metrics.put("downloading", durations.get("downloading"));
        var snapshot = new Snapshot(metrics, traffic.selectByUserId(uid));
        if (cache != null) cache.put(key,snapshot,java.time.Duration.ofMinutes(5));
        return snapshot;
    }

    public record Snapshot(Map<String, String> metrics, LifetimeTraffic traffic) { }

    public record CareerView(
            @Schema(description = "Career metrics encoded as decimal strings to preserve 64-bit precision.",
                    implementation = CareerMetrics.class)
            Map<String, String> metrics,
            @Schema(description = "Lifetime traffic totals. Null when none have been recorded.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            LifetimeTraffic traffic
    ) { }

    @Schema(additionalPropertiesSchema = CareerMetricValue.class)
    private record CareerMetrics(
            @Schema(description = "Total recorded ban reports.", pattern = DECIMAL_INTEGER, example = "0") String ban,
            @Schema(description = "Ban reports on the current and preceding six UTC calendar dates.",
                    pattern = DECIMAL_INTEGER, example = "0") String banRecent,
            @Schema(description = "Total recorded client feature discoveries.", pattern = DECIMAL_INTEGER, example = "0") String feature,
            @Schema(description = "Client feature discoveries on the current and preceding six UTC calendar dates.",
                    pattern = DECIMAL_INTEGER, example = "0") String featureRecent,
            @Schema(description = "Total recorded swarm inspections.", pattern = DECIMAL_INTEGER, example = "0") String swarm,
            @Schema(description = "Swarm inspections on the current and preceding six UTC calendar dates.",
                    pattern = DECIMAL_INTEGER, example = "0") String swarmRecent,
            @Schema(description = "Total recorded peer observations.", pattern = DECIMAL_INTEGER, example = "0") String observation,
            @Schema(description = "Peer observations on the current and preceding six UTC calendar dates.",
                    pattern = DECIMAL_INTEGER, example = "0") String observationRecent,
            @Schema(description = "Full days since the Sparkle user registered.", pattern = DECIMAL_INTEGER, example = "0") String days,
            @Schema(description = "Recorded seeding duration in seconds, including fractions when present.",
                    pattern = DECIMAL_SECONDS, example = "0") String seeding,
            @Schema(description = "Recorded downloading duration in seconds, including fractions when present.",
                    pattern = DECIMAL_SECONDS, example = "0") String downloading
    ) { }

    @Schema(type = "string", pattern = DECIMAL_INTEGER, example = "0")
    private static final class CareerMetricValue { }
}
