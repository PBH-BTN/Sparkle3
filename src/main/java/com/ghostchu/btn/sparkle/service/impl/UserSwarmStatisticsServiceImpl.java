package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.mapper.UserSwarmStatisticMapper;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.IUserSwarmStatisticsService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.dto.UserSwarmStatisticTrackRankingDto;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class UserSwarmStatisticsServiceImpl implements IUserSwarmStatisticsService {
    static final Duration RANKING_CACHE_TTL = Duration.ofMinutes(10);
    private static final int TOP_LIMIT = 500;
    private static final int HASH_BATCH_SIZE = 1000;
    private static final String READY_FIELD = "__ready__";

    private final UserSwarmStatisticMapper userSwarmStatisticMapper;
    private final IUserService userService;
    private final AdminConfigService adminConfigService;
    private final BtnRuntimeConfigService btnConfigService;
    private final RedisTemplate<String, String> stringRedisTemplate;
    private final Object rebuildLock = new Object();

    public UserSwarmStatisticsServiceImpl(
            UserSwarmStatisticMapper userSwarmStatisticMapper,
            IUserService userService,
            AdminConfigService adminConfigService,
            BtnRuntimeConfigService btnConfigService,
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> stringRedisTemplate
    ) {
        this.userSwarmStatisticMapper = userSwarmStatisticMapper;
        this.userService = userService;
        this.adminConfigService = adminConfigService;
        this.btnConfigService = btnConfigService;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public @NotNull List<UserSwarmStatisticTrackRankingDto> getUsersRanking() {
        RankingQuery query = currentQuery();
        try {
            String suffix = cacheKeySuffix(query);
            String topKey = RedisKeyConstant.TRAFFIC_RANKING_TOP_PREFIX.getKey() + suffix;
            String cached = stringRedisTemplate.opsForValue().get(topKey);
            if (cached != null) {
                return deserializeList(cached);
            }
            return loadSnapshotForTop(query);
        } catch (Exception exception) {
            log.warn("Unable to read traffic ranking from Redis, falling back to database", exception);
            return userSwarmStatisticMapper.calcUsersRanking(
                    query.fromDay(),
                    query.throughDay(),
                    query.sentOtherAckWeight(),
                    query.sentSelfWeight(),
                    query.receivedOtherAckWeight(),
                    query.receivedSelfWeight(),
                    query.systemUids()
            );
        }
    }

    @Override
    public @Nullable UserSwarmStatisticTrackRankingDto getUserRanking(long userId) {
        RankingQuery query = currentQuery();
        try {
            String suffix = cacheKeySuffix(query);
            String usersKey = RedisKeyConstant.TRAFFIC_RANKING_USERS_PREFIX.getKey() + suffix;
            HashOperations<String, String, String> hashOps = stringRedisTemplate.opsForHash();
            List<String> values = hashOps.multiGet(usersKey, List.of(READY_FIELD, Long.toString(userId)));
            if (values != null && values.size() == 2 && values.get(0) != null) {
                String entry = values.get(1);
                return entry == null ? null : deserializeEntry(entry);
            }
            return loadSnapshotForUser(query, userId);
        } catch (Exception exception) {
            log.warn("Unable to read user {} traffic rank from Redis, falling back to database", userId, exception);
            return userSwarmStatisticMapper.calcUserRanking(
                    userId,
                    query.fromDay(),
                    query.throughDay(),
                    query.sentOtherAckWeight(),
                    query.sentSelfWeight(),
                    query.receivedOtherAckWeight(),
                    query.receivedSelfWeight(),
                    query.systemUids()
            );
        }
    }

    @Override
    public @Nullable UserSwarmStatisticTrackRankingDto getUserWindowTraffic(long userId) {
        DayWindow window = currentWindow();
        return userSwarmStatisticMapper.selectUserWindowTraffic(
                userId,
                window.fromDay(),
                window.throughDay()
        );
    }

    @Override
    public void clearRankingCache() {
        stringRedisTemplate.opsForValue().increment(RedisKeyConstant.TRAFFIC_RANKING_GENERATION.getKey());
    }

    private List<UserSwarmStatisticTrackRankingDto> loadSnapshotForTop(RankingQuery query) {
        synchronized (rebuildLock) {
            String suffix = cacheKeySuffix(query);
            String topKey = RedisKeyConstant.TRAFFIC_RANKING_TOP_PREFIX.getKey() + suffix;
            String cached = stringRedisTemplate.opsForValue().get(topKey);
            if (cached != null) {
                return deserializeList(cached);
            }
            return rebuildAndCache(query, suffix).top();
        }
    }

    private @Nullable UserSwarmStatisticTrackRankingDto loadSnapshotForUser(RankingQuery query, long userId) {
        synchronized (rebuildLock) {
            String suffix = cacheKeySuffix(query);
            String usersKey = RedisKeyConstant.TRAFFIC_RANKING_USERS_PREFIX.getKey() + suffix;
            HashOperations<String, String, String> hashOps = stringRedisTemplate.opsForHash();
            List<String> values = hashOps.multiGet(usersKey, List.of(READY_FIELD, Long.toString(userId)));
            if (values != null && values.size() == 2 && values.get(0) != null) {
                String entry = values.get(1);
                return entry == null ? null : deserializeEntry(entry);
            }
            return rebuildAndCache(query, suffix).byUserId().get(userId);
        }
    }

    private RankingSnapshot rebuildAndCache(RankingQuery query, String suffix) {
        String topKey = RedisKeyConstant.TRAFFIC_RANKING_TOP_PREFIX.getKey() + suffix;
        String usersKey = RedisKeyConstant.TRAFFIC_RANKING_USERS_PREFIX.getKey() + suffix;

        List<UserSwarmStatisticTrackRankingDto> all = userSwarmStatisticMapper.calcAllUsersRanking(
                query.fromDay(),
                query.throughDay(),
                query.sentOtherAckWeight(),
                query.sentSelfWeight(),
                query.receivedOtherAckWeight(),
                query.receivedSelfWeight(),
                query.systemUids()
        );
        List<UserSwarmStatisticTrackRankingDto> top = all.size() > TOP_LIMIT
                ? List.copyOf(all.subList(0, TOP_LIMIT))
                : List.copyOf(all);
        Map<Long, UserSwarmStatisticTrackRankingDto> byUserId = new LinkedHashMap<>(Math.max(16, all.size()));
        for (UserSwarmStatisticTrackRankingDto item : all) {
            if (item.getUserId() != null) {
                byUserId.put(item.getUserId(), item);
            }
        }
        writeSnapshotToRedis(topKey, usersKey, top, all);
        return new RankingSnapshot(top, byUserId);
    }

    private void writeSnapshotToRedis(
            String topKey,
            String usersKey,
            List<UserSwarmStatisticTrackRankingDto> top,
            List<UserSwarmStatisticTrackRankingDto> all
    ) {
        try {
            HashOperations<String, String, String> hashOps = stringRedisTemplate.opsForHash();
            Map<String, String> batch = new LinkedHashMap<>(Math.min(HASH_BATCH_SIZE, all.size()) + 1);
            batch.put(READY_FIELD, "1");
            for (UserSwarmStatisticTrackRankingDto item : all) {
                if (item.getUserId() == null) {
                    continue;
                }
                batch.put(Long.toString(item.getUserId()), serializeEntry(item));
                if (batch.size() >= HASH_BATCH_SIZE) {
                    hashOps.putAll(usersKey, batch);
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) {
                hashOps.putAll(usersKey, batch);
            }
            stringRedisTemplate.expire(usersKey, RANKING_CACHE_TTL);
            stringRedisTemplate.opsForValue().set(topKey, serializeList(top), RANKING_CACHE_TTL);
        } catch (Exception exception) {
            log.warn("Unable to write traffic ranking snapshot to Redis", exception);
        }
    }

    private String cacheKeySuffix(RankingQuery query) {
        String generation = stringRedisTemplate.opsForValue().get(RedisKeyConstant.TRAFFIC_RANKING_GENERATION.getKey());
        String gen = generation == null || generation.isBlank() ? "0" : generation;
        String ignored = query.systemUids() == null || query.systemUids().isEmpty()
                ? "-"
                : query.systemUids().stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
        return gen + ":" + query.fromDay() + ":" + query.throughDay()
                + ":" + query.sentOtherAckWeight()
                + ":" + query.sentSelfWeight()
                + ":" + query.receivedOtherAckWeight()
                + ":" + query.receivedSelfWeight()
                + ":" + Integer.toHexString(ignored.hashCode());
    }

    private static String serializeList(List<UserSwarmStatisticTrackRankingDto> entries) {
        if (entries.isEmpty()) {
            return "";
        }
        return entries.stream()
                .map(UserSwarmStatisticsServiceImpl::serializeEntry)
                .collect(Collectors.joining("\n"));
    }

    private static List<UserSwarmStatisticTrackRankingDto> deserializeList(String payload) {
        if (payload == null || payload.isEmpty()) {
            return List.of();
        }
        String[] lines = payload.split("\n");
        List<UserSwarmStatisticTrackRankingDto> entries = new ArrayList<>(lines.length);
        for (String line : lines) {
            if (!line.isEmpty()) {
                entries.add(deserializeEntry(line));
            }
        }
        return entries;
    }

    private static String serializeEntry(UserSwarmStatisticTrackRankingDto dto) {
        return value(dto.getRank()) + ","
                + value(dto.getUserId()) + ","
                + value(dto.getSentTrafficOtherAck()) + ","
                + value(dto.getReceivedTrafficOtherAck()) + ","
                + value(dto.getSentTrafficSelfReport()) + ","
                + value(dto.getReceivedTrafficSelfReport());
    }

    private static UserSwarmStatisticTrackRankingDto deserializeEntry(String raw) {
        String[] parts = raw.split(",", 6);
        return new UserSwarmStatisticTrackRankingDto(
                Long.parseLong(parts[0]),
                Long.parseLong(parts[1]),
                Long.parseLong(parts[2]),
                Long.parseLong(parts[3]),
                Long.parseLong(parts[4]),
                Long.parseLong(parts[5])
        );
    }

    private static long value(Long val) {
        return val == null ? 0L : val;
    }

    private RankingQuery currentQuery() {
        DayWindow window = currentWindow();
        return new RankingQuery(
                window.fromDay(),
                window.throughDay(),
                btnConfigService.doubleValue("rankingWeights", "sentTrafficOtherAck"),
                btnConfigService.doubleValue("rankingWeights", "sentTrafficSelfReport"),
                btnConfigService.doubleValue("rankingWeights", "receivedTrafficOtherAck"),
                btnConfigService.doubleValue("rankingWeights", "receivedTrafficSelfReport"),
                userService.getSystemUids()
        );
    }

    private DayWindow currentWindow() {
        int windowDays = Math.max(1, adminConfigService.get().swarmStatisticsWindowDays());
        LocalDate throughDay = LocalDate.now(ZoneOffset.UTC);
        LocalDate fromDay = throughDay.minusDays(windowDays - 1L);
        return new DayWindow(fromDay, throughDay);
    }

    private record DayWindow(LocalDate fromDay, LocalDate throughDay) {
    }

    private record RankingQuery(
            LocalDate fromDay,
            LocalDate throughDay,
            double sentOtherAckWeight,
            double sentSelfWeight,
            double receivedOtherAckWeight,
            double receivedSelfWeight,
            List<Long> systemUids
    ) {
    }

    private record RankingSnapshot(
            List<UserSwarmStatisticTrackRankingDto> top,
            Map<Long, UserSwarmStatisticTrackRankingDto> byUserId
    ) {
    }
}
