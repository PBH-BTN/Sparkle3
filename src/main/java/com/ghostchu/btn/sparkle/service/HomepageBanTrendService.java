package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.ui.dto.HomepageBanTrendModels.DailyBanTrends;
import com.ghostchu.btn.sparkle.mapper.HomepageBanTrendMapper;
import com.ghostchu.btn.sparkle.mapper.HomepageBanTrendMapper.DailyModuleCount;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
@Slf4j
public class HomepageBanTrendService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private static final long AGGREGATE_ACCESS_CACHE_MILLIS = 60_000L;
    private static final TypeReference<List<DailyBanTrends>> DAILY_BAN_TRENDS_LIST = new TypeReference<>() { };

    private final HomepageBanTrendMapper mapper;
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;
    private final ConcurrentMap<String, Object> cacheLocks = new ConcurrentHashMap<>();
    private volatile Boolean aggregateAccessible;
    private volatile long aggregateAccessCheckedAt;

    public HomepageBanTrendService(
            HomepageBanTrendMapper mapper,
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redisTemplate,
            ObjectMapper objectMapper
    ) {
        this.mapper = mapper;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public List<DailyBanTrends> daily(LocalDate from, LocalDate to) {
        String cacheKey = cacheKey(from, to);
        List<DailyBanTrends> cached = readCache(cacheKey);
        if (cached != null) {
            return cached;
        }
        Object lock = cacheLocks.computeIfAbsent(cacheKey, ignored -> new Object());
        synchronized (lock) {
            cached = readCache(cacheKey);
            if (cached != null) {
                return cached;
            }
            List<DailyBanTrends> loaded = queryDaily(from, to);
            writeCache(cacheKey, loaded);
            return loaded;
        }
    }

    public void refreshCache() {
        evictAllCache();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate from = today.minusDays(29);
        String cacheKey = cacheKey(from, today);
        Object lock = cacheLocks.computeIfAbsent(cacheKey, ignored -> new Object());
        synchronized (lock) {
            writeCache(cacheKey, queryDaily(from, today));
        }
    }

    private List<DailyBanTrends> queryDaily(LocalDate from, LocalDate to) {
        OffsetDateTime startAt = from.atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime endAt = to.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC);
        boolean useAggregate = aggregateAvailable();
        List<DailyModuleCount> rows;
        try {
            rows = mapper.selectDailyModuleCounts(startAt, endAt, useAggregate);
        } catch (Exception exception) {
            if (!useAggregate) {
                throw exception;
            }
            log.warn("Ban trend continuous aggregate query failed, falling back to raw ban_history", exception);
            aggregateAccessible = false;
            aggregateAccessCheckedAt = System.currentTimeMillis();
            rows = mapper.selectDailyModuleCounts(startAt, endAt, false);
        }

        var days = new LinkedHashMap<LocalDate, Map<String, Long>>();
        for (DailyModuleCount row : rows) {
            if (row == null || row.day() == null) {
                continue;
            }
            String module = (row.moduleName() == null || row.moduleName().isBlank())
                    ? "Unknown"
                    : row.moduleName();
            days.computeIfAbsent(row.day(), ignored -> new LinkedHashMap<>())
                    .merge(module, row.count(), Long::sum);
        }
        return days.entrySet().stream()
                .map(entry -> new DailyBanTrends(entry.getKey().toString(), entry.getValue()))
                .toList();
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
            log.warn("Unable to check dashboard_ban_daily_module availability: {}", exception.getMessage());
            aggregateAccessible = false;
            aggregateAccessCheckedAt = now;
            return false;
        }
    }

    private String cacheKey(LocalDate from, LocalDate to) {
        return RedisKeyConstant.HOME_BAN_TRENDS_PREFIX.getKey() + from + ":" + to;
    }

    private List<DailyBanTrends> readCache(String key) {
        if (redisTemplate == null) {
            return null;
        }
        try {
            String value = redisTemplate.opsForValue().get(key);
            if (value == null) {
                return null;
            }
            return objectMapper.readValue(value, DAILY_BAN_TRENDS_LIST);
        } catch (Exception exception) {
            return null;
        }
    }

    private void writeCache(String key, List<DailyBanTrends> value) {
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(value), CACHE_TTL);
        } catch (Exception ignored) {
            // Statistics remain available when Redis is temporarily unavailable.
        }
    }

    private void evictAllCache() {
        if (redisTemplate == null) {
            return;
        }
        try {
            Set<String> keys = redisTemplate.keys(RedisKeyConstant.HOME_BAN_TRENDS_PREFIX.getKey() + "*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        } catch (Exception exception) {
            log.warn("Unable to evict home ban trends cache: {}", exception.getMessage());
        }
    }
}
