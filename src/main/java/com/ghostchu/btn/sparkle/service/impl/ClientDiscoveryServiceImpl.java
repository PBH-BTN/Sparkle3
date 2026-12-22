package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.dto.ClientDiscoveryQueryDto;
import com.ghostchu.btn.sparkle.entity.ClientDiscovery;
import com.ghostchu.btn.sparkle.mapper.ClientDiscoveryMapper;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.ClientFeatureService;
import com.ghostchu.btn.sparkle.service.IClientDiscoveryService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.util.HexUtil;
import com.ghostchu.btn.sparkle.util.RedisBloomFilter;
import com.google.common.hash.Hashing;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode.CONTAINS;
import static com.ghostchu.btn.sparkle.service.impl.PeerRecordFilters.Text;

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
public class ClientDiscoveryServiceImpl extends ServiceImpl<ClientDiscoveryMapper, ClientDiscovery> implements IClientDiscoveryService {
    private static final Duration KNOWN_HASHES_TTL = Duration.ofHours(24);
    // 256 KB fixed-memory Bloom filter (2,097,152 bits, k=5): ~0.04% FPR at 100k unique clients, strictly bounded memory
    private static final RedisBloomFilter KNOWN_HASHES_FILTER = new RedisBloomFilter(2_097_152L, 5);

    @Autowired
    private com.ghostchu.btn.sparkle.service.CareerIngestionService careerIngestionService;
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "peer_id", "peer_client_name", "client_type", "client_semver", "found_at"
    );

    @Autowired
    private ClientFeatureService features;
    @Autowired
    private AdminConfigService adminConfigService;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired(required = false)
    @Qualifier("stringStringRedisTemplate")
    private RedisTemplate<String, String> stringStringRedisTemplate;
    @Autowired(required = false)
    private BtnRuntimeConfigService btnConfigService;

    @Override
    public int deleteUnknown(long operatorId) {
        int deleted = baseMapper.deleteUnknown();
        if (deleted > 0) {
            evictKnownHashesCache();
        }
        log.info("User {} deleted {} Unknown client discovery records", operatorId, deleted);
        return deleted;
    }

    @Override
    public void handleClientDiscovery(long userAppId, List<Pair<String, String>> data) {
        if (!adminConfigService.get().clientDiscoveryEnabled()) return;
        if (data == null || data.isEmpty()) return;
        var parser = features.parser();
        Map<Long, ClientDiscovery> deduped = new LinkedHashMap<>();
        OffsetDateTime foundAt = OffsetDateTime.now();
        for (Pair<String, String> pair : data) {
            if (pair == null) continue;
            var peerIdIn = pair.getKey();
            var peerClientName = pair.getValue();
            if (peerIdIn == null && peerClientName == null) continue;
            // 设置默认值
            String peerId = HexUtil.cutPeerId(peerIdIn);
            // 截断 PeerID，去掉末尾随机字符串，只保留前面的 -qB1234-
            peerId = peerId != null ? peerId.substring(0, Math.min(peerId.length(), 8)) : null;
            String clientSemver = null;

            if (shouldSkipPeer(peerId, peerClientName)) continue;
            // 处理 PeerId
            var parsed = parser.parse(peerIdIn);
            if (parsed != null) {
                if (parsed.peerId() != null) {
                    peerId = parsed.peerId();
                }
                clientSemver = parsed.major() + "." + parsed.minor() + "." + parsed.patch() + "." + parsed.hotpatch();
            }
            long hash = Hashing.sha256().hashString(peerId + "@" + peerClientName, StandardCharsets.UTF_8).asLong();
            if (deduped.containsKey(hash)) {
                continue;
            }
            String clientType = parser.classify(HexUtil.sanitizeU0(peerId), HexUtil.sanitizeU0(peerClientName), parsed);
            ClientDiscovery clientDiscovery = new ClientDiscovery()
                    .setHash(hash)
                    .setPeerId(HexUtil.sanitizeU0(peerId))
                    .setPeerClientName(HexUtil.sanitizeU0(peerClientName))
                    .setFoundAt(foundAt)
                    .setFoundUserappsId(userAppId)
                    .setClientType(clientType)
                    .setClientSemver(clientSemver);
            deduped.put(hash, clientDiscovery);
        }
        if (deduped.isEmpty()) {
            return;
        }

        boolean bloomEnabled = isBloomFilterEnabled();
        Set<String> knownHashes;
        if (bloomEnabled) {
            List<String> hashStrings = deduped.keySet().stream().map(String::valueOf).toList();
            knownHashes = KNOWN_HASHES_FILTER.mightContainBatch(
                    stringStringRedisTemplate,
                    RedisKeyConstant.CLIENT_DISCOVERY_KNOWN_HASHES.getKey(),
                    hashStrings
            );
        } else {
            knownHashes = Set.of();
        }
        List<ClientDiscovery> clientDiscoveryList = new ArrayList<>(deduped.size());
        for (Map.Entry<Long, ClientDiscovery> entry : deduped.entrySet()) {
            if (!knownHashes.contains(String.valueOf(entry.getKey()))) {
                clientDiscoveryList.add(entry.getValue());
            }
        }
        if (clientDiscoveryList.isEmpty()) {
            return;
        }

        clientDiscoveryList.sort(Comparator.comparingLong(ClientDiscovery::getHash));
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var inserted = new HashSet<>(baseMapper.batchInsertReturning(clientDiscoveryList));
            var discovered = clientDiscoveryList.stream().filter(row -> inserted.remove(row.getHash())).toList();
            if (!discovered.isEmpty()) {
                careerIngestionService.featuresByApp(userAppId, discovered);
            }
        });
        if (bloomEnabled) {
            List<String> committedHashes = clientDiscoveryList.stream()
                    .map(row -> String.valueOf(row.getHash()))
                    .toList();
            KNOWN_HASHES_FILTER.addBatch(
                    stringStringRedisTemplate,
                    RedisKeyConstant.CLIENT_DISCOVERY_KNOWN_HASHES.getKey(),
                    committedHashes,
                    Duration.ofSeconds(bloomFilterTtlSeconds())
            );
        }
    }

    private boolean isBloomFilterEnabled() {
        return btnConfigService == null
                || btnConfigService.booleanValue("clientDiscoveryCache", "clientDiscoveryBloomFilterEnabled");
    }

    private long bloomFilterTtlSeconds() {
        if (btnConfigService == null) return KNOWN_HASHES_TTL.toSeconds();
        long v = btnConfigService.longValue("clientDiscoveryCache", "clientDiscoveryBloomFilterTtlSeconds");
        return v > 0 ? v : KNOWN_HASHES_TTL.toSeconds();
    }

    private void evictKnownHashesCache() {
        if (stringStringRedisTemplate == null) {
            return;
        }
        try {
            stringStringRedisTemplate.delete(RedisKeyConstant.CLIENT_DISCOVERY_KNOWN_HASHES.getKey());
        } catch (Exception e) {
            log.debug("Failed to evict known client discovery Bloom filter from Redis", e);
        }
    }

    static boolean shouldSkipPeer(@Nullable String peerId, @Nullable String peerClientName) {
        if (peerId == null) return false;
        if (peerId.startsWith("-XL0012")
                && peerClientName != null
                && peerClientName.startsWith("-XL0012-")) {
            return true;
        }
        if (peerClientName != null
                && peerClientName.startsWith("Gopeed")
                && !peerId.startsWith("-GP")) {
            return true;
        }
        if (peerClientName != null && peerClientName.startsWith("FDM")) {
            return true;
        }
        if (peerId.startsWith("FD6") || peerId.startsWith("MG-3")){
            return true;
        }
        return false;
    }

    @Override
    public @NotNull IPage<ClientDiscovery> queryClientDiscovery(@NotNull ClientDiscoveryQueryDto query,
                                                               @NotNull Page<ClientDiscovery> page) {
        var result = this.baseMapper.selectPage(page, buildQuery(query));
        if (!result.getRecords().isEmpty()) {
            var parser = features.parser();
            result.getRecords().forEach(row -> row.setSuspicious(parser.suspicious(
                    row.getClientType(), row.getPeerId(), row.getPeerClientName())));
        }
        return result;
    }

    public static QueryWrapper<ClientDiscovery> buildQuery(ClientDiscoveryQueryDto query) {
        var wrapper = new QueryWrapper<ClientDiscovery>();
        Text.PEER_ID.match(wrapper, query.getPeerId(), query.getPeerIdMatchMode(), CONTAINS);
        Text.CLIENT_NAME.match(wrapper, query.getPeerClientName(), query.getPeerClientNameMatchMode(), CONTAINS);
        Text.VERSION.match(wrapper, query.getClientSemver(), null, CONTAINS);
        String clientType = query.getClientType();
        wrapper.eq(clientType != null && !clientType.isBlank(), "client_type", clientType);

        String sortBy = query.getSortBy();
        String sortOrder = query.getSortOrder();
        String sort = sortBy != null && SORTABLE_FIELDS.contains(sortBy) ? sortBy : "found_at";
        String order = (sortOrder != null && !sortOrder.isBlank()) ? sortOrder : "desc";
        if ("desc".equalsIgnoreCase(order)) {
            wrapper.orderByDesc(sort);
        } else {
            wrapper.orderByAsc(sort);
        }

        return wrapper;
    }

    @Override
    public @NotNull List<String> getAllClientTypes() {
        QueryWrapper<ClientDiscovery> wrapper = new QueryWrapper<>();
        wrapper.select("DISTINCT client_type")
                .isNotNull("client_type")
                .orderByAsc("client_type");

        return this.baseMapper.selectList(wrapper)
                .stream()
                .map(ClientDiscovery::getClientType)
                .distinct()
                .collect(Collectors.toList());
    }

}
