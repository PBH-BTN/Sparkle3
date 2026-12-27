package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.Torrent;
import com.ghostchu.btn.sparkle.mapper.TorrentMapper;
import com.ghostchu.btn.sparkle.service.ITorrentService;
import com.ghostchu.btn.sparkle.service.TorrentNameCryptoService;
import com.ghostchu.btn.sparkle.service.TorrentRegistration;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.util.RedisBloomFilter;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
public class TorrentServiceImpl extends ServiceImpl<TorrentMapper, Torrent> implements ITorrentService {
    private static final Duration REDIS_CACHE_TTL = Duration.ofMinutes(10);
    private static final long ADMIT_BUCKET_SECONDS = 300L;

    @Autowired(required = false)
    private TorrentNameCryptoService torrentNameCryptoService;
    private static final Duration ADMIT_BF_TTL = Duration.ofMinutes(10);
    // 256 KB fixed-size Bloom admission filter: prevents one-hit-wonder torrents from bloating Redis
    private static final RedisBloomFilter ADMISSION_FILTER = new RedisBloomFilter(2_097_152L, 4);
    private static final int DB_CHUNK_SIZE = 500;

    @Autowired
    @Qualifier("stringStringRedisTemplate")
    private RedisTemplate<String, String> stringStringRedisTemplate;

    @Autowired(required = false)
    private BtnRuntimeConfigService btnConfigService;

    @Override
    public @Nullable Torrent getTorrentByTorrentIdentifier(@NotNull String torrentIdentifier) {
        return baseMapper.findTorrentByIdentifier(torrentIdentifier);
    }

    @Override
    public @NotNull TorrentRegistration getOrCreateTorrent(
            @NotNull String identifier,
            @Nullable Long size,
            @Nullable Boolean isPrivate,
            @Nullable String infoHash,
            @Nullable String torrentName
    ) {
        Map<String, TorrentRegistration> result = getOrCreateTorrents(List.of(
                new TorrentSpec(identifier, size, isPrivate, infoHash, torrentName)
        ));
        return result.get(identifier);
    }

    @Override
    public @NotNull Map<String, TorrentRegistration> getOrCreateTorrents(@NotNull Collection<TorrentSpec> specs) {
        if (specs.isEmpty()) {
            return Map.of();
        }

        // Deduplicate by identifier so neither Redis multiGet nor PostgreSQL ON CONFLICT DO UPDATE sees duplicates.
        Map<String, TorrentSpec> deduped = new LinkedHashMap<>();
        for (TorrentSpec spec : specs) {
            if (spec == null || spec.identifier() == null) {
                continue;
            }
            deduped.merge(spec.identifier(), spec, TorrentServiceImpl::mergeSpec);
        }
        if (deduped.isEmpty()) {
            return Map.of();
        }

        List<String> allIdentifiers = new ArrayList<>(deduped.keySet());
        Map<String, TorrentRegistration> resolved = new HashMap<>(allIdentifiers.size());
        Map<String, TorrentRegistration> toCache = new HashMap<>();

        // 1. Batch lookup from Redis
        List<String> redisMissing = lookupFromRedis(allIdentifiers, resolved);

        // 2. Batch lookup remaining from DB
        List<String> dbMissing = new ArrayList<>();
        if (!redisMissing.isEmpty()) {
            Map<String, Torrent> foundInDb = new HashMap<>(redisMissing.size());
            for (int i = 0; i < redisMissing.size(); i += DB_CHUNK_SIZE) {
                List<String> chunk = redisMissing.subList(i, Math.min(i + DB_CHUNK_SIZE, redisMissing.size()));
                List<Torrent> rows = baseMapper.findTorrentsByIdentifiers(chunk);
                if (rows != null) {
                    for (Torrent row : rows) {
                        if (row != null && row.getTorrentIdentifier() != null) {
                            foundInDb.put(row.getTorrentIdentifier(), row);
                        }
                    }
                }
            }
            for (String identifier : redisMissing) {
                Torrent existing = foundInDb.get(identifier);
                if (existing != null) {
                    TorrentRegistration reg = toRegistration(existing);
                    resolved.put(identifier, reg);
                    toCache.put(identifier, reg);
                } else {
                    dbMissing.add(identifier);
                }
            }
        }

        // 3. Batch upsert still-missing torrents in deterministic ascending identifier order to prevent deadlocks
        if (!dbMissing.isEmpty()) {
            dbMissing.sort(Comparator.naturalOrder());
            OffsetDateTime now = OffsetDateTime.now();
            List<Torrent> toInsert = new ArrayList<>(dbMissing.size());
            for (String identifier : dbMissing) {
                TorrentSpec spec = deduped.get(identifier);
                toInsert.add(new Torrent()
                        .setTorrentIdentifier(identifier)
                        .setSize(spec.size() != null ? spec.size() : 0L)
                        .setPrivateTorrent(spec.isPrivate())
                        .setInfoHash(spec.infoHash())
                        .setTorrentName(torrentNameCryptoService != null
                                ? torrentNameCryptoService.encrypt(spec.torrentName())
                                : spec.torrentName())
                        .setLastSeenAt(now));
            }
            for (int i = 0; i < toInsert.size(); i += DB_CHUNK_SIZE) {
                List<Torrent> chunk = toInsert.subList(i, Math.min(i + DB_CHUNK_SIZE, toInsert.size()));
                List<Torrent> upserted = baseMapper.batchUpsert(chunk);
                if (upserted != null) {
                    for (Torrent row : upserted) {
                        if (row != null && row.getTorrentIdentifier() != null) {
                            TorrentRegistration reg = toRegistration(row);
                            resolved.put(row.getTorrentIdentifier(), reg);
                            toCache.put(row.getTorrentIdentifier(), reg);
                        }
                    }
                }
            }
        }

        // 4. Admit repeated torrents into Redis via fixed-memory Bloom admission filter to avoid one-hit-wonder bloat
        if (!toCache.isEmpty()) {
            writeAdmittedToRedis(toCache);
        }

        return resolved;
    }

    private List<String> lookupFromRedis(List<String> identifiers, Map<String, TorrentRegistration> resolved) {
        if (stringStringRedisTemplate == null) {
            return identifiers;
        }
        List<String> keys = new ArrayList<>(identifiers.size());
        String prefix = RedisKeyConstant.TORRENT_META_PREFIX.getKey();
        for (String identifier : identifiers) {
            keys.add(prefix + identifier);
        }
        List<String> cachedValues;
        try {
            cachedValues = stringStringRedisTemplate.opsForValue().multiGet(keys);
        } catch (Exception e) {
            log.debug("Failed to batch-read torrent metadata from Redis, falling back to DB", e);
            return identifiers;
        }
        if (cachedValues == null || cachedValues.size() != identifiers.size()) {
            return identifiers;
        }
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < identifiers.size(); i++) {
            String identifier = identifiers.get(i);
            TorrentRegistration parsed = decodeRegistration(cachedValues.get(i));
            if (parsed != null) {
                resolved.put(identifier, parsed);
            } else {
                missing.add(identifier);
            }
        }
        return missing;
    }

    private void writeAdmittedToRedis(Map<String, TorrentRegistration> candidates) {
        if (stringStringRedisTemplate == null || candidates.isEmpty()) {
            return;
        }
        boolean admitEnabled = isAdmitFilterEnabled();
        Set<String> admitted;
        if (admitEnabled) {
            long bucketSec = admitBucketSeconds();
            Duration bfTtl = Duration.ofSeconds(admitTtlSeconds());
            String admitKey = RedisKeyConstant.TORRENT_ADMIT_BF_PREFIX.getKey()
                    + (Instant.now().getEpochSecond() / bucketSec);
            admitted = ADMISSION_FILTER.checkAndAddBatch(
                    stringStringRedisTemplate,
                    admitKey,
                    candidates.keySet(),
                    bfTtl
            );
            if (admitted.isEmpty()) {
                return;
            }
        } else {
            admitted = candidates.keySet();
        }
        String prefix = RedisKeyConstant.TORRENT_META_PREFIX.getKey();
        long ttlSeconds = metaTtlSeconds();
        try {
            stringStringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                for (String identifier : admitted) {
                    TorrentRegistration reg = candidates.get(identifier);
                    if (reg == null) {
                        continue;
                    }
                    byte[] keyBytes = (prefix + identifier).getBytes(StandardCharsets.UTF_8);
                    byte[] valBytes = encodeRegistration(reg).getBytes(StandardCharsets.UTF_8);
                    connection.stringCommands().setEx(keyBytes, ttlSeconds, valBytes);
                }
                return null;
            });
        } catch (Exception e) {
            log.debug("Failed to write admitted torrent metadata to Redis", e);
        }
    }

    private long metaTtlSeconds() {
        if (btnConfigService == null) return REDIS_CACHE_TTL.toSeconds();
        long v = btnConfigService.longValue("torrentCache", "torrentMetaTtlSeconds");
        return v > 0 ? v : REDIS_CACHE_TTL.toSeconds();
    }

    private boolean isAdmitFilterEnabled() {
        return btnConfigService == null || btnConfigService.booleanValue("torrentCache", "torrentAdmitFilterEnabled");
    }

    private long admitBucketSeconds() {
        if (btnConfigService == null) return ADMIT_BUCKET_SECONDS;
        long v = btnConfigService.longValue("torrentCache", "torrentAdmitBucketSeconds");
        return v > 0 ? v : ADMIT_BUCKET_SECONDS;
    }

    private long admitTtlSeconds() {
        if (btnConfigService == null) return ADMIT_BF_TTL.toSeconds();
        long v = btnConfigService.longValue("torrentCache", "torrentAdmitTtlSeconds");
        return v > 0 ? v : ADMIT_BF_TTL.toSeconds();
    }

    private static TorrentSpec mergeSpec(TorrentSpec existing, TorrentSpec incoming) {
        Long mergedSize = maxNullable(existing.size(), incoming.size());
        Boolean mergedPrivate = existing.isPrivate() != null ? existing.isPrivate() : incoming.isPrivate();
        String mergedHash = existing.infoHash() != null ? existing.infoHash() : incoming.infoHash();
        String mergedName = existing.torrentName() != null ? existing.torrentName() : incoming.torrentName();
        return new TorrentSpec(existing.identifier(), mergedSize, mergedPrivate, mergedHash, mergedName);
    }

    private static @Nullable Long maxNullable(@Nullable Long a, @Nullable Long b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return Math.max(a, b);
    }

    private static TorrentRegistration toRegistration(Torrent torrent) {
        return new TorrentRegistration(
                torrent.getId(),
                torrent.getSize() == null ? 0L : torrent.getSize()
        );
    }

    static String encodeRegistration(TorrentRegistration registration) {
        return registration.id() + ":" + registration.size();
    }

    static @Nullable TorrentRegistration decodeRegistration(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        int sep = raw.indexOf(':');
        if (sep <= 0 || sep >= raw.length() - 1) {
            return null;
        }
        try {
            long id = Long.parseLong(raw, 0, sep, 10);
            long size = Long.parseLong(raw, sep + 1, raw.length(), 10);
            return new TorrentRegistration(id, size);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
