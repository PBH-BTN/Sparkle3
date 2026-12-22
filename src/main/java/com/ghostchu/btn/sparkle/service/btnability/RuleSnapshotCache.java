package com.ghostchu.btn.sparkle.service.btnability;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
@Slf4j
public class RuleSnapshotCache {
    private static final Duration SNAPSHOT_TTL = Duration.ofSeconds(30);
    private static final List<String> ALL_SNAPSHOT_KEYS = List.of(
            RedisKeyConstant.RULE_IP_DENYLIST_VERSION.getKey(),
            RedisKeyConstant.RULE_IP_DENYLIST_VALUE.getKey(),
            RedisKeyConstant.RULE_IP_ALLOWLIST_VERSION.getKey(),
            RedisKeyConstant.RULE_IP_ALLOWLIST_VALUE.getKey(),
            RedisKeyConstant.RULE_IP_PERMISSIVELIST_VERSION.getKey(),
            RedisKeyConstant.RULE_IP_PERMISSIVELIST_VALUE.getKey(),
            RedisKeyConstant.RULE_PEER_IDENTITY_VERSION.getKey(),
            RedisKeyConstant.RULE_PEER_IDENTITY_VALUE.getKey()
    );

    @Nullable
    private final RedisTemplate<String, String> stringStringRedisTemplate;
    @Autowired(required = false)
    private BtnRuntimeConfigService btnConfigService;

    @Autowired
    public RuleSnapshotCache(
            @Autowired(required = false) @Qualifier("stringStringRedisTemplate")
            @Nullable RedisTemplate<String, String> stringStringRedisTemplate
    ) {
        this.stringStringRedisTemplate = stringStringRedisTemplate;
    }

    public @Nullable String getVersion(RedisKeyConstant versionKey) {
        return getVersion(versionKey, null);
    }

    public @Nullable String getVersion(RedisKeyConstant versionKey, @Nullable String profileHash) {
        if (stringStringRedisTemplate == null || snapshotTtlSeconds() <= 0) {
            return null;
        }
        String redisKey = keyFor(versionKey, profileHash);
        try {
            return stringStringRedisTemplate.opsForValue().get(redisKey);
        } catch (Exception e) {
            log.debug("Failed to read rule snapshot version {} from Redis", redisKey, e);
            return null;
        }
    }

    public @Nullable String getValue(RedisKeyConstant valueKey) {
        return getValue(valueKey, null);
    }

    public @Nullable String getValue(RedisKeyConstant valueKey, @Nullable String profileHash) {
        if (stringStringRedisTemplate == null || snapshotTtlSeconds() <= 0) {
            return null;
        }
        String redisKey = keyFor(valueKey, profileHash);
        try {
            return stringStringRedisTemplate.opsForValue().get(redisKey);
        } catch (Exception e) {
            log.debug("Failed to read rule snapshot value {} from Redis", redisKey, e);
            return null;
        }
    }

    public @Nullable Snapshot getSnapshot(RedisKeyConstant versionKey, RedisKeyConstant valueKey) {
        return getSnapshot(versionKey, valueKey, null);
    }

    public @Nullable Snapshot getSnapshot(
            RedisKeyConstant versionKey,
            RedisKeyConstant valueKey,
            @Nullable String profileHash
    ) {
        if (stringStringRedisTemplate == null || snapshotTtlSeconds() <= 0) {
            return null;
        }
        String resolvedVersionKey = keyFor(versionKey, profileHash);
        String resolvedValueKey = keyFor(valueKey, profileHash);
        try {
            List<String> values = stringStringRedisTemplate.opsForValue().multiGet(
                    List.of(resolvedVersionKey, resolvedValueKey)
            );
            if (values == null || values.size() != 2 || values.get(0) == null || values.get(1) == null) {
                return null;
            }
            return new Snapshot(values.get(0), values.get(1));
        } catch (Exception e) {
            log.debug("Failed to read rule snapshot {} from Redis", resolvedVersionKey, e);
            return null;
        }
    }

    public void putSnapshot(RedisKeyConstant versionKey, RedisKeyConstant valueKey, String version, String value) {
        putSnapshot(versionKey, valueKey, null, version, value);
    }

    public void putSnapshot(
            RedisKeyConstant versionKey,
            RedisKeyConstant valueKey,
            @Nullable String profileHash,
            String version,
            String value
    ) {
        if (stringStringRedisTemplate == null || version == null || value == null) {
            return;
        }
        long ttlSec = snapshotTtlSeconds();
        if (ttlSec <= 0) {
            return;
        }
        boolean customProfile = profileHash != null && !profileHash.isBlank();
        String resolvedVersionKey = keyFor(versionKey, profileHash);
        String resolvedValueKey = keyFor(valueKey, profileHash);
        byte[] verKeyBytes = resolvedVersionKey.getBytes(StandardCharsets.UTF_8);
        byte[] verValBytes = version.getBytes(StandardCharsets.UTF_8);
        byte[] valKeyBytes = resolvedValueKey.getBytes(StandardCharsets.UTF_8);
        byte[] valValBytes = value.getBytes(StandardCharsets.UTF_8);
        byte[] indexKeyBytes = customProfile
                ? RedisKeyConstant.RULE_CUSTOM_SNAPSHOT_KEYS.getKey().getBytes(StandardCharsets.UTF_8)
                : null;
        long indexTtlSec = ttlSec + 5L;
        try {
            stringStringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                connection.stringCommands().setEx(verKeyBytes, ttlSec, verValBytes);
                connection.stringCommands().setEx(valKeyBytes, ttlSec, valValBytes);
                if (indexKeyBytes != null) {
                    connection.setCommands().sAdd(indexKeyBytes, verKeyBytes, valKeyBytes);
                    connection.keyCommands().expire(indexKeyBytes, indexTtlSec);
                }
                return null;
            });
        } catch (Exception e) {
            log.debug("Failed to write rule snapshot {} to Redis", resolvedVersionKey, e);
        }
    }

    public void evictAll() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doEvictAll();
                }
            });
            return;
        }
        doEvictAll();
    }

    private void doEvictAll() {
        if (stringStringRedisTemplate == null) {
            return;
        }
        try {
            List<String> keysToDelete = new ArrayList<>(ALL_SNAPSHOT_KEYS);
            SetOperations<String, String> setOps = stringStringRedisTemplate.opsForSet();
            if (setOps != null) {
                String indexKey = RedisKeyConstant.RULE_CUSTOM_SNAPSHOT_KEYS.getKey();
                Set<String> customKeys = setOps.members(indexKey);
                if (customKeys != null && !customKeys.isEmpty()) {
                    keysToDelete.addAll(customKeys);
                    keysToDelete.add(indexKey);
                }
            }
            stringStringRedisTemplate.delete(keysToDelete);
        } catch (Exception e) {
            log.debug("Failed to evict rule snapshots from Redis", e);
        }
    }

    private static String keyFor(RedisKeyConstant key, @Nullable String profileHash) {
        if (profileHash == null || profileHash.isBlank()) {
            return key.getKey();
        }
        return key.getKey() + ":" + profileHash;
    }

    private long snapshotTtlSeconds() {
        if (btnConfigService == null) return SNAPSHOT_TTL.toSeconds();
        long v = btnConfigService.longValue("ruleSnapshotCache", "ruleSnapshotTtlSeconds");
        return v >= 0 ? v : SNAPSHOT_TTL.toSeconds();
    }

    public record Snapshot(String version, String value) {
    }
}
