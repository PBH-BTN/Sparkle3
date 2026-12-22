package com.ghostchu.btn.sparkle.util;

import com.google.common.hash.HashCode;
import com.google.common.hash.Hashing;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fixed-memory Bloom filter backed by standard Redis bitmap commands (GETBIT/SETBIT).
 * Works on any Redis/Valkey instance without requiring external modules.
 */
@Slf4j
public final class RedisBloomFilter {
    private final long bitCount;
    private final long bitMask;
    private final int hashFunctions;

    /**
     * @param bitCount      must be a positive power of two (e.g. 2_097_152 bits = 256 KB fixed memory)
     * @param hashFunctions number of bit probes per item (typically 4 or 5)
     */
    public RedisBloomFilter(long bitCount, int hashFunctions) {
        if (bitCount <= 0 || (bitCount & (bitCount - 1)) != 0) {
            throw new IllegalArgumentException("bitCount must be a positive power of two");
        }
        if (hashFunctions <= 0) {
            throw new IllegalArgumentException("hashFunctions must be positive");
        }
        this.bitCount = bitCount;
        this.bitMask = bitCount - 1;
        this.hashFunctions = hashFunctions;
    }

    public long[] offsets(String value) {
        HashCode hash = Hashing.murmur3_128().hashString(value, StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.wrap(hash.asBytes()).order(ByteOrder.LITTLE_ENDIAN);
        long h1 = buf.getLong();
        long h2 = buf.getLong();
        long[] result = new long[hashFunctions];
        for (int i = 0; i < hashFunctions; i++) {
            result[i] = (h1 + (long) i * h2) & bitMask;
        }
        return result;
    }

    /**
     * Checks membership for a batch of items in a single Redis pipeline round-trip.
     * Returns the subset of items whose bits are all set.
     */
    public Set<String> mightContainBatch(
            @Nullable RedisTemplate<String, String> redis,
            String key,
            Collection<String> items
    ) {
        if (redis == null || items == null || items.isEmpty()) {
            return Set.of();
        }
        List<String> uniqueItems = new ArrayList<>(new LinkedHashSet<>(items));
        Map<String, long[]> itemOffsets = new HashMap<>(uniqueItems.size());
        List<Long> uniqueOffsets = new ArrayList<>();
        Map<Long, Integer> offsetIndex = new HashMap<>();
        for (String item : uniqueItems) {
            long[] offs = offsets(item);
            itemOffsets.put(item, offs);
            for (long off : offs) {
                if (!offsetIndex.containsKey(off)) {
                    offsetIndex.put(off, uniqueOffsets.size());
                    uniqueOffsets.add(off);
                }
            }
        }
        byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
        List<Object> results;
        try {
            results = redis.executePipelined((RedisCallback<Object>) connection -> {
                for (Long off : uniqueOffsets) {
                    connection.stringCommands().getBit(keyBytes, off);
                }
                return null;
            });
        } catch (Exception e) {
            log.debug("Redis Bloom filter GETBIT batch failed for key {}", key, e);
            return Set.of();
        }
        if (results == null || results.size() < uniqueOffsets.size()) {
            return Set.of();
        }
        Set<String> present = new HashSet<>();
        for (String item : uniqueItems) {
            boolean allSet = true;
            for (long off : itemOffsets.get(item)) {
                int idx = offsetIndex.get(off);
                if (!Boolean.TRUE.equals(results.get(idx))) {
                    allSet = false;
                    break;
                }
            }
            if (allSet) {
                present.add(item);
            }
        }
        return present;
    }

    /**
     * Adds a batch of items in a single Redis pipeline round-trip and refreshes the key TTL.
     */
    public void addBatch(
            @Nullable RedisTemplate<String, String> redis,
            String key,
            Collection<String> items,
            Duration ttl
    ) {
        if (redis == null || items == null || items.isEmpty()) {
            return;
        }
        Set<Long> uniqueOffsets = new HashSet<>();
        for (String item : items) {
            for (long off : offsets(item)) {
                uniqueOffsets.add(off);
            }
        }
        if (uniqueOffsets.isEmpty()) {
            return;
        }
        byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
        long ttlSec = ttl.toSeconds();
        try {
            redis.executePipelined((RedisCallback<Object>) connection -> {
                for (Long off : uniqueOffsets) {
                    connection.stringCommands().setBit(keyBytes, off, true);
                }
                connection.keyCommands().expire(keyBytes, ttlSec);
                return null;
            });
        } catch (Exception e) {
            log.debug("Redis Bloom filter SETBIT batch failed for key {}", key, e);
        }
    }

    /**
     * Atomically checks and adds items using SETBIT's previous-value return in a single pipeline round-trip.
     * Returns the subset of items that were ALREADY present before this call (ideal for admission filtering).
     */
    public Set<String> checkAndAddBatch(
            @Nullable RedisTemplate<String, String> redis,
            String key,
            Collection<String> items,
            Duration ttl
    ) {
        if (redis == null || items == null || items.isEmpty()) {
            return Set.of();
        }
        List<String> uniqueItems = new ArrayList<>(new LinkedHashSet<>(items));
        Map<String, long[]> itemOffsets = new HashMap<>(uniqueItems.size());
        List<Long> uniqueOffsets = new ArrayList<>();
        Map<Long, Integer> offsetIndex = new HashMap<>();
        for (String item : uniqueItems) {
            long[] offs = offsets(item);
            itemOffsets.put(item, offs);
            for (long off : offs) {
                if (!offsetIndex.containsKey(off)) {
                    offsetIndex.put(off, uniqueOffsets.size());
                    uniqueOffsets.add(off);
                }
            }
        }
        byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
        long ttlSec = ttl.toSeconds();
        List<Object> results;
        try {
            results = redis.executePipelined((RedisCallback<Object>) connection -> {
                for (Long off : uniqueOffsets) {
                    connection.stringCommands().setBit(keyBytes, off, true);
                }
                connection.keyCommands().expire(keyBytes, ttlSec);
                return null;
            });
        } catch (Exception e) {
            log.debug("Redis Bloom filter checkAndAdd batch failed for key {}", key, e);
            return Set.of();
        }
        if (results == null || results.size() < uniqueOffsets.size()) {
            return Set.of();
        }
        Set<String> alreadyPresent = new HashSet<>();
        for (String item : uniqueItems) {
            boolean allPreviouslySet = true;
            for (long off : itemOffsets.get(item)) {
                int idx = offsetIndex.get(off);
                if (!Boolean.TRUE.equals(results.get(idx))) {
                    allPreviouslySet = false;
                    break;
                }
            }
            if (allPreviouslySet) {
                alreadyPresent.add(item);
            }
        }
        return alreadyPresent;
    }

    public long bitCount() {
        return bitCount;
    }

    public int hashFunctions() {
        return hashFunctions;
    }
}
