package com.ghostchu.btn.sparkle.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnBan;
import com.ghostchu.btn.sparkle.controller.ui.banhistory.dto.BanHistoryQueryDto;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.mapper.BanHistoryMapper;
import com.ghostchu.btn.sparkle.service.BanSubmissionGuard;
import com.ghostchu.btn.sparkle.service.IBanHistoryService;
import com.ghostchu.btn.sparkle.service.ITorrentService;
import com.ghostchu.btn.sparkle.service.TorrentRegistration;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.service.points.PointAwardContext;
import com.ghostchu.btn.sparkle.service.points.PointRulesService;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.dto.PeerTrafficSummaryResultDto;
import com.ghostchu.btn.sparkle.service.dto.UniversalCountDto;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import com.ghostchu.btn.sparkle.service.moderation.BanStructuredData;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.math.BigInteger;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode.PREFIX;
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
public class BanHistoryServiceImpl extends ServiceImpl<BanHistoryMapper, BanHistory> implements IBanHistoryService {
    @Autowired
    private com.ghostchu.btn.sparkle.service.CareerIngestionService careerIngestionService;
    private static final String DISTINCT_MODULE_NAMES_CACHE_KEY = "sparkle:banhistory:module_names:distinct_cache";
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "populate_time", "torrent_id", "peer_ip", "peer_port", "peer_id",
            "peer_client_name", "peer_progress", "module_name", "rule", "insert_time"
    );
    @Autowired
    private ITorrentService torrentService;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private IPDBManager geoIPManager;
    @Autowired
    @Qualifier("stringStringRedisTemplate")
    private RedisTemplate<String, String> stringStringRedisTemplate;
    @Autowired
    private PointAwardContext pointAwardContext;
    @Autowired
    private PointRulesService pointRulesService;
    @Autowired
    private BanSubmissionGuard banSubmissionGuard;
    @Autowired
    private BtnRuntimeConfigService btnConfigService;
    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Override
    public void syncBanHistory(
            @NotNull String submitterIp,
            long userAppId,
            long userId,
            @NotNull List<BtnBan> bans
    ) {
        var nowTime = OffsetDateTime.now(ZoneOffset.UTC);
        var oldest = nowTime.minusDays(7);
        var newest = nowTime.plusHours(1);
        var candidates = bans.stream().map(ban -> {
            if (ban.getBanAt() == null || ban.getModule() == null || ban.getTorrentIdentifier() == null) {
                return null;
            }
            var banAt = ban.getBanAt().toInstant().atOffset(ZoneOffset.UTC);
            if (banAt.isBefore(oldest) || banAt.isAfter(newest)
                    || ban.getModule().endsWith("IdleConnectionDosProtection")
                    || ban.getModule().endsWith("AntiVampire")) {
                return null;
            }
            return new BanSubmissionGuard.Candidate(ban, InetAddress.ofLiteral(ban.getPeerIp()), banAt);
        }).filter(Objects::nonNull).toList();
        if (candidates.isEmpty()) {
            return;
        }
        var torrentSpecs = candidates.stream()
                .map(candidate -> {
                    var btnBan = candidate.ban();
                    return new ITorrentService.TorrentSpec(
                            btnBan.getTorrentIdentifier(),
                            btnBan.getTorrentSize(),
                            btnBan.isTorrentIsPrivate(),
                            null,
                            null
                    );
                })
                .toList();
        Map<String, TorrentRegistration> resolvedTorrents = torrentService.getOrCreateTorrents(torrentSpecs);
        var prepared = new java.util.HashMap<BanSubmissionGuard.Candidate, BanHistory>();
        for (var candidate : candidates) {
            var btnBan = candidate.ban();
            Map<String, Object> structuredDataMap = btnBan.getParsedStructuredData();
            if (structuredDataMap == null) {
                structuredDataMap = BanStructuredData.parse(objectMapper, btnBan.getStructuredData());
            }
            var inet = candidate.ip();
            TorrentRegistration registration = resolvedTorrents.get(btnBan.getTorrentIdentifier());
            if (registration == null) {
                continue;
            }
            prepared.put(candidate, new BanHistory()
                    .setInsertTime(nowTime)
                    .setPopulateTime(candidate.banAt())
                    .setUserappsId(userAppId)
                    .setTorrentId(registration.id())
                    .setPeerIp(inet)
                    .setPeerPort(btnBan.getPeerPort())
                    .setPeerId(btnBan.getPeerId())
                    .setPeerClientName(btnBan.getPeerClientName())
                    .setPeerProgress(btnBan.getPeerProgress())
                    .setPeerFlags(btnBan.getPeerFlag())
                    .setReporterProgress(btnBan.getDownloaderProgress())
                    .setToPeerTraffic(btnBan.getToPeerTraffic())
                    .setFromPeerTraffic(btnBan.getFromPeerTraffic())
                    .setModuleName(btnBan.getModule())
                    .setRule(btnBan.getRule())
                    .setDescription(btnBan.getDescription())
                    .setPeerGeoip(StoredPeerGeoIp.from(geoIPManager.queryIPDB(inet).geoData().get()))
                    .setStructuredData(structuredDataMap)
                    .setExtensions(btnBan.getExtensions()));
        }
        var settings = banSubmissionGuard.settings();
        long heartbeatWindow = btnConfigService.reportingWindowMillis("heartbeat");
        var list = new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            var accepted = banSubmissionGuard.filter(userAppId, candidates, nowTime, settings)
                    .stream().map(prepared::get).toList();
            if (!accepted.isEmpty()) {
                for (int i = 0; i < accepted.size(); i += 500) {
                    baseMapper.batchInsert(accepted.subList(i, Math.min(i + 500, accepted.size())));
                }
                careerIngestionService.bans(userId, accepted, heartbeatWindow);
            }
            return accepted;
        });
        if (!list.isEmpty()) {
            pointAwardContext.recordConfigured(userId, PointCategory.BAN_HISTORY, list.size(), 0);
            long ruleHitCount = list.stream()
                    .filter(ban -> ban.getRule() != null && !ban.getRule().isBlank())
                    .count();
            if (ruleHitCount > 0) {
                pointAwardContext.recordConfigured(
                        userId,
                        PointCategory.RULE_HIT_IP,
                        ruleHitCount,
                        0
                );
            }

            long wastedUploadBytes = 0;
            for (BanHistory ban : list) {
                long traffic = ban.getToPeerTraffic();
                if (traffic > 0) {
                    wastedUploadBytes = wastedUploadBytes > Long.MAX_VALUE - traffic
                            ? Long.MAX_VALUE
                            : wastedUploadBytes + traffic;
                }
            }
            long wastedPoints = BigInteger.valueOf(wastedUploadBytes)
                    .multiply(BigInteger.valueOf(
                            pointRulesService.points(PointCategory.WASTED_UPLOAD)
                    ))
                    .divide(BigInteger.valueOf(1_048_576L)
                            .multiply(BigInteger.valueOf(
                                    pointRulesService.wastedUploadMib()
                            )))
                    .min(BigInteger.valueOf(Long.MAX_VALUE))
                    .longValue();
            if (wastedPoints > 0) {
                pointAwardContext.record(
                        userId,
                        PointCategory.WASTED_UPLOAD,
                        wastedPoints,
                        list.size(),
                        wastedUploadBytes
                );
            }
        }
    }

    @Override
    public @NotNull IPage<BanHistory> fetchBanHistory(@NotNull OffsetDateTime afterTime, @Nullable String peerIp, @Nullable Long torrentId, @Nullable List<String> moduleNames, @NotNull Page<BanHistory> page) {
        QueryWrapper<BanHistory> wrapper = new QueryWrapper<BanHistory>()
                .eq(torrentId != null, "torrent_id", torrentId)
                .ge("populate_time", afterTime)
                .in(moduleNames != null && !moduleNames.isEmpty(), "module_name", moduleNames)
                .orderByDesc("populate_time");

        // Peer IP filter - supports both single IP and CIDR notation using <<= operator
        if (peerIp != null && !peerIp.isBlank()) {
            wrapper.apply("peer_ip <<= {0}::inet", peerIp.trim());
            page.setOptimizeCountSql(false); // workarond for c.b.m.e.p.i.PaginationInnerInterceptor   : optimize this sql to a count sql has exception, sql:"SELECT  id,userapps_id,user_downloader,torrent_id,peer_ip,peer_port,peer_id,peer_client_name,peer_progress,from_peer_traffic,to_peer_traffic,from_peer_traffic_offset,to_peer_traffic_offset,flags,first_time_seen,last_time_seen,user_progress  FROM swarm_tracker      WHERE  (last_time_seen >= ? AND peer_ip <<= ?::inet) ORDER BY last_time_seen DESC", exception java.util.concurrent.ExecutionException: net.sf.jsqlparser.parser.ParseException: Encountered unexpected token: "<<" "<<" at line 1, column 306. Was expecting one of: ")"
            page.setOptimizeJoinOfCountSql(false);
        }

        return this.baseMapper.selectPage(page, wrapper);
    }

    @Override
    public @Nullable PeerTrafficSummaryResultDto sumPeerIpTraffic(@NotNull OffsetDateTime afterTimestamp, @NotNull String peerIp) {
        return this.baseMapper.sumPeerIpTraffic(afterTimestamp, peerIp);
    }

    @Override
    public long countPeerTorrents(@NotNull OffsetDateTime afterTimestamp, @NotNull String peerIp, boolean includePrivate) {
        return this.baseMapper.countPeerTorrents(afterTimestamp, peerIp, includePrivate);
    }

    @Override
    public @NotNull QueryResult queryBanHistory(@NotNull BanHistoryQueryDto queryDto) {
        var query = prepareQuery(queryDto, OffsetDateTime.now(ZoneOffset.UTC));
        // Pagination
        int page = (queryDto.getPage() != null && queryDto.getPage() > 0) ? queryDto.getPage() : 1;
        int size = (queryDto.getSize() != null && queryDto.getSize() > 0)
                ? Math.min(queryDto.getSize(), 100)
                : 100;

        Page<BanHistory> pageRequest = new Page<>(page, size);

        pageRequest.setSearchCount(!queryDto.isSkipCount() && query.filtered());
        if (queryDto.getPeerIp() != null && !queryDto.getPeerIp().isBlank()) {
            // The count optimizer cannot parse PostgreSQL's network containment operator.
            pageRequest.setOptimizeCountSql(false);
        }

        return new QueryResult(this.baseMapper.selectPage(pageRequest, query.wrapper()), query.range());
    }

    public static QueryWrapper<BanHistory> buildQuery(BanHistoryQueryDto queryDto, OffsetDateTime now) {
        return prepareQuery(queryDto, now).wrapper();
    }

    private static TimeRange resolveTimeRange(BanHistoryQueryDto queryDto, OffsetDateTime now) {
        OffsetDateTime populateTimeStart = Objects.requireNonNullElse(queryDto.getPopulateTimeStart(), now.minusDays(7));
        OffsetDateTime populateTimeEnd = Objects.requireNonNullElse(queryDto.getPopulateTimeEnd(), now);

        if (populateTimeStart.isAfter(populateTimeEnd)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ban_history_range_reversed");
        }

        if (populateTimeEnd.isAfter(populateTimeStart.withOffsetSameInstant(ZoneOffset.UTC).plusMonths(3))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ban_history_range_too_long");
        }
        return new TimeRange(populateTimeStart, populateTimeEnd);
    }

    public record PreparedQuery(QueryWrapper<BanHistory> wrapper, TimeRange range, boolean filtered) {}

    public static PreparedQuery prepareQuery(BanHistoryQueryDto queryDto, OffsetDateTime now) {
        TimeRange range = resolveTimeRange(queryDto, now);
        QueryWrapper<BanHistory> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq(queryDto.getModuleName() != null && !queryDto.getModuleName().isBlank(), "module_name", queryDto.getModuleName());
        PeerRecordFilters.applyModules(queryWrapper, queryDto.getModules());
        PeerRecordFilters.address(queryWrapper, queryDto.getPeerIp(), queryDto.getPeerPort(), queryDto.getTorrentId());
        GeoIpPredicates.apply(queryWrapper, queryDto.getGeoIp());
        Text.PEER_ID.match(queryWrapper, queryDto.getPeerId(), queryDto.getPeerIdMatchMode(), PREFIX);
        Text.CLIENT_NAME.match(queryWrapper, queryDto.getPeerClientName(), queryDto.getPeerClientNameMatchMode(), PREFIX);
        Text.RULE.match(queryWrapper, queryDto.getRule(), queryDto.getRuleMatchMode(), PREFIX);
        Text.DESCRIPTION.match(queryWrapper, queryDto.getDescription(), queryDto.getDescriptionMatchMode(), PREFIX);

        // The default seven-day window alone should not trigger a count.
        boolean filtered = !queryWrapper.isEmptyOfNormal()
                || queryDto.getPopulateTimeStart() != null || queryDto.getPopulateTimeEnd() != null;
        queryWrapper.ge("populate_time", range.populateTimeStart()).le("populate_time", range.populateTimeEnd());

        // Sorting
        String requestedSort = queryDto.getSortBy();
        String sortBy = requestedSort != null && SORTABLE_FIELDS.contains(requestedSort)
                ? requestedSort
                : "populate_time";
        String sortOrder = queryDto.getSortOrder() != null ? queryDto.getSortOrder().toLowerCase() : "desc";

        if ("asc".equals(sortOrder)) {
            queryWrapper.orderByAsc(sortBy);
        } else {
            queryWrapper.orderByDesc(sortBy);
        }

        return new PreparedQuery(queryWrapper, range, filtered);
    }


    @SneakyThrows
    @Override
    public @NotNull List<String> getDistinctModuleNames() {
        String cache = stringStringRedisTemplate.opsForValue().get(DISTINCT_MODULE_NAMES_CACHE_KEY);
        if (cache == null) {
            refreshDistinctModuleNamesCache();
            cache = stringStringRedisTemplate.opsForValue().get(DISTINCT_MODULE_NAMES_CACHE_KEY);
        }
        return objectMapper.readValue(cache, new TypeReference<>() {
        });
    }

    @MonitoredScheduledTask(
            id = "ban-module-name-cache",
            group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.ban-module-name-cache.name",
            descriptionKey = "admin.tasks.items.ban-module-name-cache.description",
            expression = "${sparkle.banhistory.refresh-module-name-cache-cron}"
    )
    public void refreshDistinctModuleNamesCache() {
        List<String> moduleNames = this.baseMapper.selectObjs(
                new QueryWrapper<BanHistory>()
                        .select("DISTINCT module_name")
                        .isNotNull("module_name")
                        .orderByAsc("module_name")
        ).stream().map(Object::toString).toList();
        try {
            String serialized = objectMapper.writeValueAsString(moduleNames);
            stringStringRedisTemplate.opsForValue().set(DISTINCT_MODULE_NAMES_CACHE_KEY, serialized);
        } catch (Exception e) {
            log.error("Failed to serialize distinct module names for caching", e);
            throw new IllegalStateException(
                    "Failed to cache distinct ban module names",
                    e
            );
        }
    }

    @Override
    public long estimateCountAll() {
        return this.baseMapper.estimateCountAll();
    }

    @Override
    public @NotNull UniversalCountDto countTimeStatistics() {
        return this.baseMapper.countTimeStatistics();
    }
}
