package com.ghostchu.btn.sparkle.service.btnability;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Collection;
import java.util.List;
import java.util.Set;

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
    private SetOperations<String, String> setOps;
    private RuleSnapshotCache cache;

    @BeforeEach
    void setUp() {
        redis = mock(RedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        setOps = mock(SetOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(redis.opsForSet()).thenReturn(setOps);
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

    @Test
    void evictsTrackedCustomProfileSnapshotKeysTogetherWithDefaultKeys() {
        String customVerKey = RedisKeyConstant.RULE_IP_DENYLIST_VERSION.getKey() + ":abc123";
        String customValKey = RedisKeyConstant.RULE_IP_DENYLIST_VALUE.getKey() + ":abc123";
        when(setOps.members(RedisKeyConstant.RULE_CUSTOM_SNAPSHOT_KEYS.getKey()))
                .thenReturn(Set.of(customVerKey, customValKey));

        cache.evictAll();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<String>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(redis).delete(captor.capture());
        assertTrue(captor.getValue().contains(customVerKey));
        assertTrue(captor.getValue().contains(customValKey));
        assertTrue(captor.getValue().contains(RedisKeyConstant.RULE_CUSTOM_SNAPSHOT_KEYS.getKey()));
        assertEquals(11, captor.getValue().size());
    }
}
