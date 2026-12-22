package com.ghostchu.btn.sparkle.util;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisBloomFilterTest {
    @Test
    void offsetsStayWithinFixedBitCount() {
        RedisBloomFilter filter = new RedisBloomFilter(2_097_152L, 5);
        long[] offsets = filter.offsets("test-hash-123");
        assertEquals(5, offsets.length);
        for (long off : offsets) {
            assertTrue(off >= 0 && off < 2_097_152L);
        }
    }

    @Test
    void mightContainBatchReturnsOnlyItemsWithAllBitsSet() {
        RedisBloomFilter filter = new RedisBloomFilter(1024L, 3);
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        when(redis.executePipelined(any(RedisCallback.class)))
                .thenReturn(List.of(Boolean.TRUE, Boolean.TRUE, Boolean.TRUE));

        Set<String> present = filter.mightContainBatch(redis, "bf:key", List.of("alpha"));
        assertEquals(Set.of("alpha"), present);
    }

    @Test
    void checkAndAddBatchAdmitsOnlyPreviouslySeenItems() {
        RedisBloomFilter filter = new RedisBloomFilter(1024L, 3);
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        when(redis.executePipelined(any(RedisCallback.class)))
                .thenReturn(List.of(Boolean.TRUE, Boolean.FALSE, Boolean.TRUE, Boolean.TRUE));

        Set<String> admitted = filter.checkAndAddBatch(redis, "bf:key", List.of("first-time"), Duration.ofMinutes(10));
        assertTrue(admitted.isEmpty());
    }
}
