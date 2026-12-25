package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.mapper.HomeStatisticsMapper;
import com.ghostchu.btn.sparkle.service.dto.DashboardDimensionCountDto;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HomeStatisticsServiceCacheTest {
    @Test
    @SuppressWarnings("unchecked")
    void readsDirectlyFromRedisWithoutStaleLocalCache() {
        var mapper = mock(HomeStatisticsMapper.class);
        when(mapper.selectCompanionGeoIpDistribution(anyInt())).thenReturn(List.of(row("纽约", 5)));

        Map<String, String> redisStore = new ConcurrentHashMap<>();
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenAnswer(inv -> redisStore.get(inv.<String>getArgument(0)));
        doAnswer(inv -> {
            redisStore.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));

        var service = new HomeStatisticsService(mapper, redis, new ObjectMapper().findAndRegisterModules());

        // First call computes and stores in Redis
        var first = service.getCompanionStatistics();
        assertEquals("纽约", first.companionGeoIp().data().getFirst().name());
        String key = RedisKeyConstant.HOME_STATISTICS_PREFIX.getKey() + "companion";
        assertTrue(redisStore.containsKey(key));
        verify(mapper, times(1)).selectCompanionGeoIpDistribution(anyInt());

        // Second call hits Redis without touching mapper
        service.getCompanionStatistics();
        verify(mapper, times(1)).selectCompanionGeoIpDistribution(anyInt());

        // Simulating another instance evicting Redis forces immediate reload (no stale local heap cache)
        redisStore.remove(key);
        when(mapper.selectCompanionGeoIpDistribution(anyInt())).thenReturn(List.of(row("伦敦", 8)));
        var reloaded = service.getCompanionStatistics();
        assertEquals("伦敦", reloaded.companionGeoIp().data().getFirst().name());
        verify(mapper, times(2)).selectCompanionGeoIpDistribution(anyInt());
    }

    @Test
    @SuppressWarnings("unchecked")
    void fallsBackToDatabaseWhenRedisIsUnavailable() {
        var mapper = mock(HomeStatisticsMapper.class);
        when(mapper.selectCompanionGeoIpDistribution(anyInt())).thenReturn(List.of(row("东京", 3)));

        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenThrow(new RuntimeException("redis down"));
        doThrow(new RuntimeException("redis down")).when(valueOps).set(anyString(), anyString(), any(Duration.class));

        var service = new HomeStatisticsService(mapper, redis, new ObjectMapper().findAndRegisterModules());
        var result = service.getCompanionStatistics();
        assertEquals("东京", result.companionGeoIp().data().getFirst().name());
    }

    private DashboardDimensionCountDto row(String name, long value) {
        var row = new DashboardDimensionCountDto();
        row.setName(name);
        row.setValue(value);
        row.setTotal(value);
        return row;
    }
}
