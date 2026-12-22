package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.entity.Torrent;
import com.ghostchu.btn.sparkle.mapper.TorrentMapper;
import com.ghostchu.btn.sparkle.service.ITorrentService;
import com.ghostchu.btn.sparkle.service.TorrentRegistration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TorrentServiceImplTest {
    private TorrentServiceImpl service;
    private TorrentMapper mapper;
    private RedisTemplate<String, String> redis;
    private ValueOperations<String, String> valueOps;

    @BeforeEach
    void setUp() {
        service = new TorrentServiceImpl();
        mapper = mock(TorrentMapper.class);
        redis = mock(RedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "stringStringRedisTemplate", redis);
    }

    @Test
    void returnsCachedEntriesFromRedisWithoutTouchingDatabase() {
        when(valueOps.multiGet(anyList())).thenReturn(List.of("10:1024", "20:2048"));

        Map<String, TorrentRegistration> result = service.getOrCreateTorrents(List.of(
                new ITorrentService.TorrentSpec("hash-a", 1024L, false, null, null),
                new ITorrentService.TorrentSpec("hash-b", 2048L, true, null, null),
                new ITorrentService.TorrentSpec("hash-a", 512L, false, null, null)
        ));

        assertEquals(new TorrentRegistration(10L, 1024L), result.get("hash-a"));
        assertEquals(new TorrentRegistration(20L, 2048L), result.get("hash-b"));
        verifyNoInteractions(mapper);
    }

    @Test
    void batchesDbLookupSortsUpsertAndUsesBloomAdmissionFilter() {
        when(valueOps.multiGet(anyList())).thenReturn(Arrays.asList("1:100", null, null, null));
        when(mapper.findTorrentsByIdentifiers(anyList())).thenReturn(List.of(
                new Torrent().setId(2L).setTorrentIdentifier("hash-d").setSize(200L)
        ));
        when(mapper.batchUpsert(anyList())).thenAnswer(invocation -> {
            List<Torrent> rows = invocation.getArgument(0);
            return List.of(
                    new Torrent().setId(3L).setTorrentIdentifier(rows.get(0).getTorrentIdentifier()).setSize(rows.get(0).getSize()),
                    new Torrent().setId(4L).setTorrentIdentifier(rows.get(1).getTorrentIdentifier()).setSize(rows.get(1).getSize())
            );
        });
        // First-time sight in Bloom admission filter -> returns all FALSE, so no full meta key write pipeline runs
        when(redis.executePipelined(any(RedisCallback.class)))
                .thenReturn(Collections.nCopies(20, Boolean.FALSE));

        Map<String, TorrentRegistration> result = service.getOrCreateTorrents(List.of(
                new ITorrentService.TorrentSpec("hash-a", 100L, false, null, null),
                new ITorrentService.TorrentSpec("hash-d", 200L, false, null, null),
                new ITorrentService.TorrentSpec("hash-z", 300L, false, null, null),
                new ITorrentService.TorrentSpec("hash-b", 400L, false, null, null)
        ));

        assertEquals(4, result.size());
        assertEquals(new TorrentRegistration(1L, 100L), result.get("hash-a"));
        assertEquals(new TorrentRegistration(2L, 200L), result.get("hash-d"));
        assertEquals(new TorrentRegistration(3L, 400L), result.get("hash-b"));
        assertEquals(new TorrentRegistration(4L, 300L), result.get("hash-z"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Torrent>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).batchUpsert(captor.capture());
        List<String> upsertedIds = captor.getValue().stream().map(Torrent::getTorrentIdentifier).toList();
        assertEquals(List.of("hash-b", "hash-z"), upsertedIds);
        // Only the Bloom admission checkAndAdd pipeline ran (1st sight not written to full Redis keys)
        verify(redis, times(1)).executePipelined(any(RedisCallback.class));
        verify(mapper, never()).findTorrentByIdentifier(any());
        verify(mapper, never()).upsert(any());
    }
}
