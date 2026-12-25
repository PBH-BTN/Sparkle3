package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.service.IpTagService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanRankingModels.*;
import com.ghostchu.btn.sparkle.mapper.BanHistoryMapper;
import com.ghostchu.btn.sparkle.service.export.BanRankingExport;
import org.apache.ibatis.executor.result.DefaultResultContext;
import org.apache.ibatis.session.ResultHandler;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.*;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class BanRankingServiceTest {
    private final BanHistoryMapper mapper = mock(BanHistoryMapper.class);
    private final RedisTemplate<String, String> redis = mock(RedisTemplate.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final BtnRuntimeConfigService config = mock(BtnRuntimeConfigService.class);
    private final BanRankingService service = new BanRankingService(mapper, null, redis, new ObjectMapper(), tx, mock(IpTagService.class), config);

    {
        when(config.intValue("banRanking", "ipv4Prefix")).thenReturn(24);
        when(config.intValue("banRanking", "ipv6Prefix")).thenReturn(56);
    }

    private Filters modules(String... names) {
        return new Filters(null, null, null, null, null, null, null, List.of(names), null, null, null);
    }

    @Test
    void defaultsAndNormalizedKeys() {
        var q = BanRankingService.predicates(null);
        String key = service.key(q, 24, 56);
        assertTrue(q.getParamNameValuePairs().containsValue("com.ghostchu.peerbanhelper.module.impl.rule.ProgressCheatBlocker"));
        assertTrue(q.getParamNameValuePairs().containsValue("com.ghostchu.peerbanhelper.module.impl.rule.MultiDialingBlocker"));
        assertNotEquals(key, service.key(BanRankingService.predicates(modules()), 24, 56));
        assertNotEquals(key, service.key(q, 16, 56));
        assertNotEquals(key, service.key(q, 24, 64));
        assertEquals(service.key(BanRankingService.predicates(modules("b", "a", "b")), 24, 56),
                service.key(BanRankingService.predicates(modules("a", "b")), 24, 56));
        assertThrows(ResponseStatusException.class, () -> service.query(new Query(null, false, null, 1, 101)));
    }

    @Test
    void refreshReplacesCachedResultButExportKeepsOriginalSnapshot() throws Exception {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        ListOperations<String, String> lists = mock(ListOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(redis.opsForList()).thenReturn(lists);
        Map<String, String> cache = new HashMap<>();
        Map<String, List<String>> data = new HashMap<>();
        when(values.get(anyString())).thenAnswer(call -> cache.get(call.getArgument(0)));
        doAnswer(call -> cache.put(call.getArgument(0), call.getArgument(1)))
                .when(values).set(anyString(), anyString(), any(Duration.class));
        when(lists.rightPushAll(anyString(), anyCollection())).thenAnswer(call -> {
            data.put(call.getArgument(0), List.copyOf(call.<Collection<String>>getArgument(1)));
            return 2L;
        });
        when(lists.range(anyString(), anyLong(), anyLong())).thenAnswer(call ->
                data.get(call.getArgument(0)).subList(Math.toIntExact(call.getArgument(1, Long.class)),
                        Math.min(2, 1 + Math.toIntExact(call.getArgument(2, Long.class)))));
        doAnswer(call -> {
            call.<java.util.function.Consumer<org.springframework.transaction.TransactionStatus>>getArgument(0).accept(null);
            return null;
        }).when(tx).executeWithoutResult(any());
        doAnswer(call -> {
            ResultHandler<BanHistoryMapper.NetworkCount> handler = call.getArgument(3);
            var ctx = new DefaultResultContext<BanHistoryMapper.NetworkCount>();
            ctx.nextResultObject(new BanHistoryMapper.NetworkCount("192.0.2.0/24", 4, 7, null, null));
            handler.handleResult(ctx);
            ctx.nextResultObject(new BanHistoryMapper.NetworkCount("2001:db8::/56", 6, 3, null, null));
            handler.handleResult(ctx);
            return null;
        }).when(mapper).rankNetworks(any(), eq(24), eq(56), any());

        var request = new Query(null, false, null, 1, 1);
        var first = service.query(request);
        assertEquals(10, first.snapshot().bans());
        assertEquals(24, first.snapshot().ipv4Prefix());
        assertEquals(56, first.snapshot().ipv6Prefix());
        assertEquals(1, first.records().size());
        assertTrue(service.query(request).cached());
        assertNotEquals(first.snapshot(), service.query(new Query(null, true, null, 1, 1)).snapshot());
        verify(mapper, times(2)).rankNetworks(any(), eq(24), eq(56), any());
        verify(values, atLeastOnce()).set(anyString(), anyString(), eq(Duration.ofMinutes(15)));
        var output = new ByteArrayOutputStream();
        new BanRankingExport(service).write(service.snapshot(first.snapshot().id()), output);
        try (var zip = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()))) {
            assertEquals("ban-ranking.csv", zip.getNextEntry().getName());
            var csv = new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(3, csv.lines().count());
            assertTrue(csv.contains("2001:db8::/56"));
        }
        cache.clear();
        assertEquals(410, assertThrows(ResponseStatusException.class,
                () -> service.snapshot(first.snapshot().id())).getStatusCode().value());
    }
}
