package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.mapper.UserappMapper;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
import com.ghostchu.btn.sparkle.service.VersionAlertService;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
@Service
@Slf4j
public class UserappServiceImpl extends ServiceImpl<UserappMapper, Userapp> implements IUserappService {
    private static final Duration AUTH_CACHE_TTL = Duration.ofSeconds(60);
    private static final Duration AUTH_NEGATIVE_CACHE_TTL = Duration.ofSeconds(10);
    private static final Duration AUTH_INDEX_TTL = Duration.ofSeconds(65);
    private static final String NEGATIVE_SENTINEL = "__NULL__";
    private static final int LAST_SEEN_BATCH_SIZE = 500;
    private static final long LAST_SEEN_FLUSH_INTERVAL_MS = 15_000L;

    @Autowired
    private VersionAlertService versionAlertService;
    @Autowired
    private BtnRuntimeConfigService btnConfigService;
    @Autowired
    private UserAccountDeletionService accountDeletionService;
    @Autowired(required = false)
    @Qualifier("stringStringRedisTemplate")
    private RedisTemplate<String, String> stringStringRedisTemplate;
    @Autowired(required = false)
    private ObjectMapper objectMapper;

    private final AtomicReference<ConcurrentHashMap<Long, UserappMapper.LastSeenUpdate>> pendingLastSeen =
            new AtomicReference<>(new ConcurrentHashMap<>());

    @Override
    public Page<Userapp> pageByBanCount(Page<Userapp> page, QueryWrapper<Userapp> filters,
                                       OffsetDateTime start, OffsetDateTime end) {
        page.setCountId("countFilteredApplications");
        return baseMapper.pageByBanCount(page, filters, start, end);
    }

    @Nullable
    public Userapp loginViaCredential(@NotNull String appId, @NotNull String appSecret, @Nullable String installationId, @NotNull InetAddress loginIp, @Nullable String userAgent) {
        Userapp userApp;
        if (("example-app-id".equals(appId) || appId.isBlank())
                && ("example-app-secret".equals(appSecret) || appSecret.isBlank())
                && (installationId != null && !installationId.isBlank())) {
            boolean autoAccountAllowRegister = btnConfigService.booleanValue(
                    "userappAutoAccount",
                    "allowRegister"
            );
            boolean autoAccountAllowLogin = btnConfigService.booleanValue(
                    "userappAutoAccount",
                    "allowLogin"
            );
            long autoAccountHolderUid = btnConfigService.longValue(
                    "userappAutoAccount",
                    "holderUid"
            );
            // auto account logic
            String cacheKey = installCacheKey(autoAccountHolderUid, installationId);
            CacheLookup lookup = readAuthCache(cacheKey);
            Userapp autoAccountUserApp;
            if (lookup.hit()) {
                autoAccountUserApp = lookup.userapp();
            } else {
                autoAccountUserApp = baseMapper.selectOne(new QueryWrapper<Userapp>()
                        .eq("owner", autoAccountHolderUid)
                        .eq("installation_id", installationId));
                if (autoAccountUserApp != null) {
                    writeAuthCache(cacheKey, autoAccountUserApp);
                }
            }
            if (autoAccountUserApp == null) {
                if (!autoAccountAllowRegister) return null;
                Userapp newRegister = new Userapp();
                newRegister.setOwner(autoAccountHolderUid);
                newRegister.setAppId("AUTOACCOUNT-" + UUID.randomUUID());
                newRegister.setAppSecret("AUTOACCOUNT-" + UUID.randomUUID());
                newRegister.setComment("Auto Account for installation ID: " + installationId);
                newRegister.setCreateIp(loginIp);
                newRegister.setCreatedAt(OffsetDateTime.now());
                newRegister.setInstallationId(installationId);
                newRegister.setBtnBypass(false);
                newRegister.setUseManagedRules(true);
                newRegister.setRuleFilterMode(RuleSubscriptionService.MODE_BLACKLIST);
                newRegister.setRuleFilterSets(List.of());
                if (baseMapper.insert(newRegister) <= 0)
                    throw new IllegalStateException("Failed to create userapp for user");
                userApp = newRegister;
                writeAuthCache(cacheKey, newRegister);
                log.info("Auto registered new userapp for installation ID {}", installationId);
            } else {
                if (!autoAccountAllowLogin) return null;
                userApp = autoAccountUserApp;
            }
        } else {
            String cacheKey = credentialCacheKey(appId, appSecret);
            CacheLookup lookup = readAuthCache(cacheKey);
            if (lookup.hit()) {
                userApp = lookup.userapp();
            } else {
                userApp = baseMapper.selectOne(new QueryWrapper<Userapp>().eq("app_id", appId).eq("app_secret", appSecret));
                if (userApp != null) {
                    writeAuthCache(cacheKey, userApp);
                } else {
                    writeNegativeAuthCache(cacheKey);
                }
            }
        }
        if (userApp != null) {
            try {
                var deletionActivity = accountDeletionService.recordApplicationActivity(
                        userApp.getOwner(),
                        userApp.getId()
                );
                if (deletionActivity
                        == UserAccountDeletionService.ApplicationActivityDecision.ACCOUNT_DELETED) {
                    return null;
                }
            } catch (Exception exception) {
                log.warn("Unable to inspect account deletion activity for user {}: {}",
                        userApp.getOwner(), exception.getMessage());
            }
            enqueueLastSeenUpdate(userApp.getId(), userAgent);
        }
        if (userApp != null) {
            try {
                versionAlertService.evaluateAsync(userApp.getOwner(), userAgent);
            } catch (Exception exception) {
                log.warn("Unable to evaluate version alert rules for user app {}: {}",
                        userApp.getId(), exception.getMessage());
            }
        }
        return userApp;
    }

    private void enqueueLastSeenUpdate(long userAppId, @Nullable String userAgent) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        UserappMapper.LastSeenUpdate update = new UserappMapper.LastSeenUpdate(userAppId, now, userAgent);
        pendingLastSeen.get().merge(userAppId, update, (existing, incoming) ->
                incoming.lastSeenAt().isBefore(existing.lastSeenAt()) ? existing : incoming
        );
    }

    @Scheduled(fixedDelay = LAST_SEEN_FLUSH_INTERVAL_MS, initialDelay = LAST_SEEN_FLUSH_INTERVAL_MS)
    @MonitoredScheduledTask(
            id = "userapp-last-seen-flush",
            group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.userapp-last-seen-flush.name",
            descriptionKey = "admin.tasks.items.userapp-last-seen-flush.description",
            scheduleType = TaskScheduleType.FIXED_DELAY,
            intervalMillis = LAST_SEEN_FLUSH_INTERVAL_MS,
            initialDelayMillis = LAST_SEEN_FLUSH_INTERVAL_MS
    )
    public void flushPendingLastSeen() {
        ConcurrentHashMap<Long, UserappMapper.LastSeenUpdate> snapshot =
                pendingLastSeen.getAndSet(new ConcurrentHashMap<>());
        if (snapshot.isEmpty()) {
            MonitoredTaskOutcome.skipped("No pending userapp last_seen_at updates");
            return;
        }
        List<UserappMapper.LastSeenUpdate> ordered = new ArrayList<>(snapshot.values());
        ordered.sort(Comparator.comparingLong(UserappMapper.LastSeenUpdate::id));
        int batchSize = lastSeenBatchSize();
        for (int i = 0; i < ordered.size(); i += batchSize) {
            List<UserappMapper.LastSeenUpdate> chunk = ordered.subList(i, Math.min(i + batchSize, ordered.size()));
            try {
                baseMapper.batchUpdateUserAppLastSeen(chunk);
            } catch (Exception e) {
                log.warn("Failed to flush {} userapp last_seen_at updates", chunk.size(), e);
            }
        }
    }

    @PreDestroy
    public void flushPendingLastSeenOnShutdown() {
        flushPendingLastSeen();
    }

    @Override
    public void evictAuthCacheById(long id) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doEvictAuthCacheById(id);
                }
            });
            return;
        }
        doEvictAuthCacheById(id);
    }

    private void doEvictAuthCacheById(long id) {
        if (stringStringRedisTemplate == null) {
            return;
        }
        String indexKey = RedisKeyConstant.USERAPP_AUTH_ID_KEYS_PREFIX.getKey() + id;
        try {
            Set<String> trackedKeys = stringStringRedisTemplate.opsForSet().members(indexKey);
            List<String> keysToDelete = new ArrayList<>();
            keysToDelete.add(indexKey);
            if (trackedKeys != null && !trackedKeys.isEmpty()) {
                keysToDelete.addAll(trackedKeys);
            }
            stringStringRedisTemplate.delete(keysToDelete);
        } catch (Exception e) {
            log.debug("Failed to evict Redis auth cache for userapp {}", id, e);
        }
    }

    private CacheLookup readAuthCache(String key) {
        if (stringStringRedisTemplate == null || objectMapper == null) {
            return CacheLookup.MISS;
        }
        try {
            String raw = stringStringRedisTemplate.opsForValue().get(key);
            if (raw == null) {
                return CacheLookup.MISS;
            }
            if (NEGATIVE_SENTINEL.equals(raw)) {
                return CacheLookup.NEGATIVE_HIT;
            }
            CachedUserapp cached = objectMapper.readValue(raw, CachedUserapp.class);
            return new CacheLookup(true, cached.toEntity());
        } catch (Exception e) {
            log.debug("Failed to read userapp auth cache from Redis, falling back to DB", e);
            return CacheLookup.MISS;
        }
    }

    private void writeAuthCache(String key, Userapp userapp) {
        if (stringStringRedisTemplate == null || objectMapper == null || userapp.getId() == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(CachedUserapp.fromEntity(userapp));
            String indexKey = RedisKeyConstant.USERAPP_AUTH_ID_KEYS_PREFIX.getKey() + userapp.getId();
            byte[] keyBytes = key.getBytes(StandardCharsets.UTF_8);
            byte[] valBytes = json.getBytes(StandardCharsets.UTF_8);
            byte[] indexBytes = indexKey.getBytes(StandardCharsets.UTF_8);
            long ttlSec = authCacheTtlSeconds();
            long indexTtlSec = ttlSec + 5L;
            stringStringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                connection.stringCommands().setEx(keyBytes, ttlSec, valBytes);
                connection.setCommands().sAdd(indexBytes, keyBytes);
                connection.keyCommands().expire(indexBytes, indexTtlSec);
                return null;
            });
        } catch (Exception e) {
            log.debug("Failed to write userapp auth cache to Redis", e);
        }
    }

    private void writeNegativeAuthCache(String key) {
        if (stringStringRedisTemplate == null) {
            return;
        }
        long negTtlSec = authNegativeCacheTtlSeconds();
        if (negTtlSec <= 0) {
            return;
        }
        try {
            stringStringRedisTemplate.opsForValue().set(key, NEGATIVE_SENTINEL, Duration.ofSeconds(negTtlSec));
        } catch (Exception e) {
            log.debug("Failed to write negative userapp auth cache to Redis", e);
        }
    }

    private long authCacheTtlSeconds() {
        if (btnConfigService == null) return AUTH_CACHE_TTL.toSeconds();
        long v = btnConfigService.longValue("userappAuthCache", "userappAuthTtlSeconds");
        return v > 0 ? v : AUTH_CACHE_TTL.toSeconds();
    }

    private long authNegativeCacheTtlSeconds() {
        if (btnConfigService == null) return AUTH_NEGATIVE_CACHE_TTL.toSeconds();
        long v = btnConfigService.longValue("userappAuthCache", "userappAuthNegativeTtlSeconds");
        return v >= 0 ? v : AUTH_NEGATIVE_CACHE_TTL.toSeconds();
    }

    private int lastSeenBatchSize() {
        if (btnConfigService == null) return LAST_SEEN_BATCH_SIZE;
        long v = btnConfigService.longValue("userappAuthCache", "userappLastSeenBatchSize");
        return v > 0 ? (int) Math.min(v, 5_000L) : LAST_SEEN_BATCH_SIZE;
    }

    private static String credentialCacheKey(String appId, String appSecret) {
        return RedisKeyConstant.USERAPP_AUTH_CRED_PREFIX.getKey() + sha256Hex(appId + "\0" + appSecret);
    }

    private static String installCacheKey(long holderUid, String installationId) {
        return RedisKeyConstant.USERAPP_AUTH_INSTALL_PREFIX.getKey() + holderUid + ":" + sha256Hex(installationId);
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private record CacheLookup(boolean hit, @Nullable Userapp userapp) {
        static final CacheLookup MISS = new CacheLookup(false, null);
        static final CacheLookup NEGATIVE_HIT = new CacheLookup(true, null);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CachedUserapp(
            Long id,
            String appId,
            String appSecret,
            OffsetDateTime createdAt,
            Long owner,
            OffsetDateTime bannedAt,
            String bannedReason,
            OffsetDateTime unbanAt,
            String comment,
            OffsetDateTime deleteAt,
            String installationId,
            String createIp,
            OffsetDateTime lastSeenAt,
            String lastUserAgent,
            Boolean btnBypass,
            Boolean useManagedRules,
            String ruleFilterMode,
            List<String> ruleFilterSets
    ) {
        static CachedUserapp fromEntity(Userapp u) {
            return new CachedUserapp(
                    u.getId(),
                    u.getAppId(),
                    u.getAppSecret(),
                    u.getCreatedAt(),
                    u.getOwner(),
                    u.getBannedAt(),
                    u.getBannedReason(),
                    u.getUnbanAt(),
                    u.getComment(),
                    u.getDeleteAt(),
                    u.getInstallationId(),
                    u.getCreateIp() != null ? u.getCreateIp().getHostAddress() : null,
                    u.getLastSeenAt(),
                    u.getLastUserAgent(),
                    u.getBtnBypass(),
                    u.getUseManagedRules(),
                    u.getRuleFilterMode(),
                    u.getRuleFilterSets() == null ? List.of() : List.copyOf(u.getRuleFilterSets())
            );
        }

        Userapp toEntity() {
            return new Userapp()
                    .setId(id)
                    .setAppId(appId)
                    .setAppSecret(appSecret)
                    .setCreatedAt(createdAt)
                    .setOwner(owner)
                    .setBannedAt(bannedAt)
                    .setBannedReason(bannedReason)
                    .setUnbanAt(unbanAt)
                    .setComment(comment)
                    .setDeleteAt(deleteAt)
                    .setInstallationId(installationId)
                    .setCreateIp(createIp != null ? InetAddress.ofLiteral(createIp) : null)
                    .setLastSeenAt(lastSeenAt)
                    .setLastUserAgent(lastUserAgent)
                    .setBtnBypass(btnBypass)
                    .setUseManagedRules(useManagedRules == null ? Boolean.TRUE : useManagedRules)
                    .setRuleFilterMode(ruleFilterMode == null ? RuleSubscriptionService.MODE_BLACKLIST : ruleFilterMode)
                    .setRuleFilterSets(ruleFilterSets == null ? List.of() : List.copyOf(ruleFilterSets));
        }
    }

    @Nullable
    public Long getUserAppLastAccess(long userAppId) {
        var userApp = baseMapper.selectOne(new QueryWrapper<Userapp>().eq("id", userAppId));
        if (userApp == null) return null;
        return userApp.getLastSeenAt().toInstant().toEpochMilli();
    }

    @Override
    public @NotNull List<Userapp> getUserAppsByUserId(long userId) {
        return baseMapper.selectList(new QueryWrapper<Userapp>().eq("owner", userId));
    }

    @Override
    public @Nullable Userapp getUserAppByAppId(String appId) {
        return baseMapper.selectOne(new QueryWrapper<Userapp>().eq("app_id", appId));
    }

    @Override
    public @NotNull Userapp resetUserApplicationSecret(long id) {
        Userapp userapp = baseMapper.selectById(id);
        if (userapp == null)
            throw new IllegalStateException("Userapp for reset application secret not found");
        userapp.setAppSecret(UUID.randomUUID().toString());
        if (baseMapper.updateById(userapp) <= 0)
            throw new IllegalStateException("Failed to reset userapp secret");
        evictAuthCacheById(id);
        return userapp;
    }

    @Override
    public @NotNull Userapp updateUserApplication(
            long id,
            @NotNull String comment,
            boolean useManagedRules,
            @NotNull String ruleFilterMode,
            @NotNull List<String> ruleFilterSets
    ) {
        Userapp userapp = baseMapper.selectById(id);
        if (userapp == null) {
            throw new IllegalStateException("Userapp for update not found");
        }
        userapp.setComment(comment);
        userapp.setUseManagedRules(useManagedRules);
        userapp.setRuleFilterMode(RuleSubscriptionService.normalizeMode(ruleFilterMode));
        userapp.setRuleFilterSets(RuleSubscriptionService.normalizeSelectedKeys(ruleFilterSets));
        if (baseMapper.updateById(userapp) <= 0) {
            throw new IllegalStateException("Failed to update userapp");
        }
        evictAuthCacheById(id);
        return userapp;
    }

    @Override
    public boolean deleteUserAppById(long id) {
        boolean deleted = baseMapper.deleteById(id) > 0;
        if (deleted) {
            evictAuthCacheById(id);
        }
        return deleted;
    }


    @Override
    public @NotNull Userapp createUserAppForUser(Long userId, String comment, InetAddress creatorIp) {
        Userapp userapp = new Userapp();
        userapp.setOwner(userId);
        userapp.setAppId(UUID.randomUUID().toString());
        userapp.setAppSecret(UUID.randomUUID().toString());
        userapp.setComment(comment);
        userapp.setCreateIp(creatorIp);
        userapp.setCreatedAt(OffsetDateTime.now());
        userapp.setUseManagedRules(true);
        userapp.setRuleFilterMode(RuleSubscriptionService.MODE_BLACKLIST);
        userapp.setRuleFilterSets(List.of());
        if (baseMapper.insert(userapp) <= 0)
            throw new IllegalStateException("Failed to create userapp for user");
        return userapp;
    }

    @Override
    public void updateUserAppLastSeen(long id, String userAgent) {
        baseMapper.updateUserAppLastThing(id, userAgent);
    }
}
