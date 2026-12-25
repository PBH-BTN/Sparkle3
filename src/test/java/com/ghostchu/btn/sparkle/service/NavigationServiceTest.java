package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.RuntimeConfigView;
import com.ghostchu.btn.sparkle.controller.admin.dto.NavigationModels.NavigationItemInput;
import com.ghostchu.btn.sparkle.entity.NavigationItem;
import com.ghostchu.btn.sparkle.mapper.NavigationItemMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NavigationServiceTest {
    @Test
    void banLadderIsIndependentOfSwarmRankingAndRespectsSavedVisibility() {
        var mapper = mock(NavigationItemMapper.class);
        var config = mock(AdminConfigService.class);
        when(config.get()).thenReturn(mock(RuntimeConfigView.class));
        var items = new LinkedHashMap<String, NavigationItem>();
        when(mapper.selectById(anyString())).thenAnswer(call -> items.get(call.getArgument(0)));
        when(mapper.insert(any(NavigationItem.class))).thenAnswer(call -> {
            NavigationItem item = call.getArgument(0);
            assertNull(items.put(item.getId(), item));
            return 1;
        });
        when(mapper.selectList(any())).thenAnswer(call -> List.copyOf(items.values()));
        var service = new NavigationService(mapper, config);
        var ladder = service.listAdmin().stream().filter(row -> row.id().equals("builtin-ban-ladder")).findFirst().orElseThrow();
        assertTrue(ladder.builtIn());
        assertEquals("封禁天梯", ladder.labelZh());
        assertTrue(service.listPublic().stream().anyMatch(row -> row.href().equals("/ban-ladder")));
        items.get(ladder.id()).setEnabled(false);
        assertFalse(new NavigationService(mapper, config).listPublic().stream().anyMatch(row -> row.id().equals(ladder.id())));
    }

    @Test
    @SuppressWarnings("unchecked")
    void cachesNavigationItemsInRedisAndEvictsOnWrite() throws Exception {
        var mapper = mock(NavigationItemMapper.class);
        var config = mock(AdminConfigService.class);
        when(config.get()).thenReturn(mock(RuntimeConfigView.class));
        var items = new LinkedHashMap<String, NavigationItem>();
        when(mapper.selectById(anyString())).thenAnswer(call -> items.get(call.getArgument(0)));
        when(mapper.insert(any(NavigationItem.class))).thenAnswer(call -> {
            NavigationItem item = call.getArgument(0);
            items.put(item.getId(), item);
            return 1;
        });
        when(mapper.selectList(any())).thenAnswer(call -> List.copyOf(items.values()));

        Map<String, String> redisStore = new ConcurrentHashMap<>();
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenAnswer(inv -> redisStore.get(inv.<String>getArgument(0)));
        doAnswer(inv -> {
            redisStore.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        when(redis.delete(anyString())).thenAnswer(inv -> redisStore.remove(inv.<String>getArgument(0)) != null);

        var objectMapper = new ObjectMapper().findAndRegisterModules();
        var service = new NavigationService(mapper, config, redis, objectMapper);

        var first = service.listAdmin();
        var second = service.listAdmin();

        assertEquals(first.size(), second.size());
        verify(mapper, times(1)).selectList(any());
        assertTrue(redisStore.containsKey(RedisKeyConstant.NAVIGATION_ITEMS.getKey()));

        service.create(new NavigationItemInput("文档", "Docs", "/docs", "file", 90, true, false), 1L);
        assertFalse(redisStore.containsKey(RedisKeyConstant.NAVIGATION_ITEMS.getKey()));

        var afterCreate = service.listAdmin();
        assertEquals(first.size() + 1, afterCreate.size());
        verify(mapper, times(2)).selectList(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void fallsBackToDatabaseWhenRedisIsUnavailable() {
        var mapper = mock(NavigationItemMapper.class);
        var config = mock(AdminConfigService.class);
        when(config.get()).thenReturn(mock(RuntimeConfigView.class));
        var items = new LinkedHashMap<String, NavigationItem>();
        when(mapper.selectById(anyString())).thenAnswer(call -> items.get(call.getArgument(0)));
        when(mapper.insert(any(NavigationItem.class))).thenAnswer(call -> {
            NavigationItem item = call.getArgument(0);
            items.put(item.getId(), item);
            return 1;
        });
        when(mapper.selectList(any())).thenAnswer(call -> List.copyOf(items.values()));

        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenThrow(new RuntimeException("redis down"));
        doThrow(new RuntimeException("redis down")).when(valueOps).set(anyString(), anyString(), any(Duration.class));

        var service = new NavigationService(mapper, config, redis, new ObjectMapper().findAndRegisterModules());
        var result = service.listAdmin();
        assertFalse(result.isEmpty());
        verify(mapper, times(1)).selectList(any());
    }
}
