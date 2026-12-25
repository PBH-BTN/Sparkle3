package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.RuntimeConfigView;
import com.ghostchu.btn.sparkle.mapper.UserSwarmStatisticMapper;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.dto.UserSwarmStatisticTrackRankingDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserSwarmStatisticsServiceImplTest {
    private final UserSwarmStatisticMapper mapper = mock(UserSwarmStatisticMapper.class);
    private final IUserService userService = mock(IUserService.class);
    private final AdminConfigService adminConfigService = mock(AdminConfigService.class);
    private final BtnRuntimeConfigService btnConfigService = mock(BtnRuntimeConfigService.class);
    @SuppressWarnings("unchecked")
    private final RedisTemplate<String, String> redis = mock(RedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    @SuppressWarnings("unchecked")
    private final HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
    private final Map<String, String> stringStore = new HashMap<>();
    private final Map<String, Map<String, String>> hashStore = new HashMap<>();
    private UserSwarmStatisticsServiceImpl service;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(valueOps);
        when(redis.opsForHash()).thenReturn(hashOps);
        when(valueOps.get(anyString())).thenAnswer(inv -> stringStore.get(inv.getArgument(0)));
        doAnswer(inv -> {
            stringStore.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        when(valueOps.increment(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            long next = Long.parseLong(stringStore.getOrDefault(key, "0")) + 1L;
            stringStore.put(key, Long.toString(next));
            return next;
        });
        doAnswer(inv -> {
            String key = inv.getArgument(0);
            Map<String, String> entries = inv.getArgument(1);
            hashStore.computeIfAbsent(key, ignored -> new HashMap<>()).putAll(entries);
            return null;
        }).when(hashOps).putAll(anyString(), anyMap());
        when(hashOps.multiGet(anyString(), anyCollection())).thenAnswer(inv -> {
            Map<String, String> map = hashStore.getOrDefault(inv.getArgument(0), Map.of());
            List<?> fields = List.copyOf(inv.getArgument(1));
            return fields.stream().map(field -> map.get(String.valueOf(field))).toList();
        });

        RuntimeConfigView config = mock(RuntimeConfigView.class);
        when(config.swarmStatisticsWindowDays()).thenReturn(7);
        when(adminConfigService.get()).thenReturn(config);
        when(userService.getSystemUids()).thenReturn(List.of(1L));
        when(btnConfigService.doubleValue("rankingWeights", "sentTrafficOtherAck")).thenReturn(20.0);
        when(btnConfigService.doubleValue("rankingWeights", "sentTrafficSelfReport")).thenReturn(10.0);
        when(btnConfigService.doubleValue("rankingWeights", "receivedTrafficOtherAck")).thenReturn(5.0);
        when(btnConfigService.doubleValue("rankingWeights", "receivedTrafficSelfReport")).thenReturn(1.0);

        service = new UserSwarmStatisticsServiceImpl(
                mapper,
                userService,
                adminConfigService,
                btnConfigService,
                redis
        );
    }

    @Test
    void cachesLeaderboardAndUserRankForTenMinutesAndInvalidatesOnClear() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate fromDay = today.minusDays(6);
        var entry = new UserSwarmStatisticTrackRankingDto(1L, 42L, 100L, 50L, 200L, 80L);
        when(mapper.calcAllUsersRanking(fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L)))
                .thenReturn(List.of(entry));
        when(mapper.selectUserWindowTraffic(42L, fromDay, today))
                .thenReturn(entry);

        assertEquals(List.of(entry), service.getUsersRanking());
        assertEquals(List.of(entry), service.getUsersRanking());
        assertEquals(entry, service.getUserRanking(42L));
        assertNull(service.getUserRanking(999L));
        assertSame(entry, service.getUserWindowTraffic(42L));

        verify(mapper, times(1)).calcAllUsersRanking(fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L));

        service.clearRankingCache();
        assertEquals("1", stringStore.get(RedisKeyConstant.TRAFFIC_RANKING_GENERATION.getKey()));
        assertEquals(entry, service.getUserRanking(42L));
        verify(mapper, times(2)).calcAllUsersRanking(fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L));
    }

    @Test
    void fallsBackToDatabaseWhenRedisFails() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate fromDay = today.minusDays(6);
        var entry = new UserSwarmStatisticTrackRankingDto(1L, 42L, 100L, 50L, 200L, 80L);
        when(valueOps.get(anyString())).thenThrow(new IllegalStateException("redis down"));
        when(mapper.calcUsersRanking(fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L)))
                .thenReturn(Arrays.asList(entry));
        when(mapper.calcUserRanking(42L, fromDay, today, 20.0, 10.0, 5.0, 1.0, List.of(1L)))
                .thenReturn(entry);

        assertEquals(List.of(entry), service.getUsersRanking());
        assertEquals(entry, service.getUserRanking(42L));
    }
}
