package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.AbuseIpDbReportView;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.AbuseIpDbView;
import com.ghostchu.btn.sparkle.service.ipquery.IpScope;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
@Slf4j
public class AbuseIpDbQueryService {
    private static final Duration FAILURE_CACHE_TTL = Duration.ofSeconds(60);

    private final AbuseIpDbSettingsService settingsService;
    private final AbuseIpDbClient client;
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    public AbuseIpDbQueryService(
            AbuseIpDbSettingsService settingsService,
            AbuseIpDbClient client,
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redisTemplate,
            ObjectMapper objectMapper
    ) {
        this.settingsService = settingsService;
        this.client = client;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public @Nullable AbuseIpDbView lookup(IpScope scope) {
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        if (!settings.hasApiKey() || !settings.queryEnabled()) {
            return null;
        }
        int hostPrefix = scope.version() == 4 ? 32 : 128;
        if (scope.prefixLength() != hostPrefix) {
            return skipped("SKIPPED_CIDR", scope.normalizedAddress(), settings.maxAgeInDays());
        }
        if (!scope.globallyRoutable()) {
            return skipped("SKIPPED_NON_PUBLIC", scope.normalizedAddress(), settings.maxAgeInDays());
        }

        String cacheKey = RedisKeyConstant.ABUSEIPDB_CHECK_PREFIX.getKey()
                + scope.normalizedAddress() + ":" + settings.maxAgeInDays();
        AbuseIpDbView cached = readCache(cacheKey);
        if (cached != null) {
            return cached.withCached(true);
        }

        AbuseIpDbClient.CheckCallResult result = client.check(
                scope.normalizedAddress(),
                settings.maxAgeInDays(),
                settings.apiKey(),
                settings.timeoutMs()
        );
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (result.success() && result.payload() != null) {
            AbuseIpDbClient.CheckPayload payload = result.payload();
            List<AbuseIpDbReportView> reports = payload.reports().stream()
                    .map(entry -> new AbuseIpDbReportView(
                            entry.reportedAt(),
                            entry.categories(),
                            entry.comment(),
                            entry.reporterCountryCode(),
                            entry.reporterCountryName()
                    ))
                    .toList();
            AbuseIpDbView view = new AbuseIpDbView(
                    "AVAILABLE",
                    payload.ipAddress() == null ? scope.normalizedAddress() : payload.ipAddress(),
                    payload.abuseConfidenceScore(),
                    payload.totalReports(),
                    payload.numDistinctUsers(),
                    payload.lastReportedAt(),
                    payload.usageType(),
                    payload.isp(),
                    payload.domain(),
                    payload.hostnames() == null ? List.of() : payload.hostnames(),
                    payload.countryCode(),
                    payload.isWhitelisted(),
                    payload.isTor(),
                    settings.maxAgeInDays(),
                    false,
                    now,
                    reports
            );
            writeCache(cacheKey, view, Duration.ofSeconds(settings.cacheTtlSeconds()));
            return view;
        }

        AbuseIpDbView fallback = skipped(
                result.rateLimited() ? "RATE_LIMITED" : "UNAVAILABLE",
                scope.normalizedAddress(),
                settings.maxAgeInDays()
        );
        writeCache(cacheKey, fallback, FAILURE_CACHE_TTL);
        return fallback;
    }

    private AbuseIpDbView skipped(String status, String ip, int maxAgeInDays) {
        return new AbuseIpDbView(
                status,
                ip,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                List.of(),
                null,
                null,
                null,
                maxAgeInDays,
                false,
                OffsetDateTime.now(ZoneOffset.UTC),
                List.of()
        );
    }

    private @Nullable AbuseIpDbView readCache(String cacheKey) {
        try {
            String raw = redisTemplate.opsForValue().get(cacheKey);
            if (raw == null || raw.isBlank()) {
                return null;
            }
            return objectMapper.readValue(raw, AbuseIpDbView.class);
        } catch (Exception exception) {
            log.debug("Unable to read AbuseIPDB lookup cache: {}", exception.getMessage());
            return null;
        }
    }

    private void writeCache(String cacheKey, AbuseIpDbView view, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(view), ttl);
        } catch (Exception exception) {
            log.debug("Unable to write AbuseIPDB lookup cache: {}", exception.getMessage());
        }
    }
}
