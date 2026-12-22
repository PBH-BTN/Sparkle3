package com.ghostchu.btn.sparkle.service.btnability;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RuleSnapshotCacheTest {
    private RedisTemplate<String, String> redis;
    private ValueOperations<String, String> valueOps;
    private RuleSnapshotCache cache;

    @BeforeEach
    void setUp() {
        redis = mock(RedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        cache = new RuleSnapshotCache(redis);
    }

    @Test
    void readsSnapshotViaSingleMultiGet() {
        when(valueOps.multiGet(anyList())).thenReturn(List.of("rev-1", "{\"version\":\"rev-1\"}"));

        RuleSnapshotCache.Snapshot snapshot = cache.getSnapshot(
                RedisKeyConstant.RULE_PEER_IDENTITY_VERSION,
                RedisKeyConstant.RULE_PEER_IDENTITY_VALUE
        );

        assertNotNull(snapshot);
        assertEquals("rev-1", snapshot.version());
        assertEquals("{\"version\":\"rev-1\"}", snapshot.value());
    }

    @Test
    void returnsNullWhenEitherVersionOrValueIsMissing() {
        when(valueOps.multiGet(anyList())).thenReturn(java.util.Arrays.asList("rev-1", null));

        RuleSnapshotCache.Snapshot snapshot = cache.getSnapshot(
                RedisKeyConstant.RULE_IP_DENYLIST_VERSION,
                RedisKeyConstant.RULE_IP_DENYLIST_VALUE
        );

        assertNull(snapshot);
    }

    @Test
    void writesBothKeysInSinglePipelineAndEvictsAllSnapshotKeys() {
        cache.putSnapshot(
                RedisKeyConstant.RULE_IP_DENYLIST_VERSION,
                RedisKeyConstant.RULE_IP_DENYLIST_VALUE,
                "rev-2",
                "192.0.2.0/24"
        );
        verify(redis).executePipelined(any(RedisCallback.class));

        cache.evictAll();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(redis).delete(captor.capture());
        assertEquals(8, captor.getValue().size());
        assertTrue(captor.getValue().contains(RedisKeyConstant.RULE_IP_DENYLIST_VERSION.getKey()));
        assertTrue(captor.getValue().contains(RedisKeyConstant.RULE_PEER_IDENTITY_VALUE.getKey()));
    }
}
