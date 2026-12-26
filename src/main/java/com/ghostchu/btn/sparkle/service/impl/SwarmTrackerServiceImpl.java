package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.security.SwarmVisibility;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnSwarm;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerQueryDto;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.entity.SwarmTrafficDelta;
import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.mapper.SwarmTrackerMapper;
import com.ghostchu.btn.sparkle.mapper.SwarmTrafficDeltaMapper;
import com.ghostchu.btn.sparkle.mapper.customresult.UserSwarmStatisticTrafficResult;
import com.ghostchu.btn.sparkle.service.CareerIngestionService;
import com.ghostchu.btn.sparkle.service.HomepageIpFlagService;
import com.ghostchu.btn.sparkle.service.HomepageStatisticsRefreshService;
import com.ghostchu.btn.sparkle.service.ISwarmTrackerService;
import com.ghostchu.btn.sparkle.service.ITorrentService;
import com.ghostchu.btn.sparkle.service.TorrentRegistration;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.retention.BatchDeleteExecutor;
import com.ghostchu.btn.sparkle.service.retention.DataRetentionCleanupExecutor;
import com.ghostchu.btn.sparkle.service.retention.DataRetentionRuleService;
import com.ghostchu.btn.sparkle.service.retention.RetentionFilterCompiler;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.points.PointAwardContext;
import com.ghostchu.btn.sparkle.service.IUserappsArchivedStatisticService;
import com.ghostchu.btn.sparkle.service.SwarmIngestionEventBus;
import com.ghostchu.btn.sparkle.service.dto.PeerTrafficSummaryResultDto;
import com.ghostchu.btn.sparkle.service.dto.UniversalCountDto;
import com.ghostchu.btn.sparkle.service.dto.PeerConcurrency;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetAddress;
import java.time.format.DateTimeParseException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode.CONTAINS;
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
public class SwarmTrackerServiceImpl extends ServiceImpl<SwarmTrackerMapper, SwarmTracker> implements ISwarmTrackerService {
    @Autowired
    private SwarmVisibility visibility;

    private static final String HIDE_PRIVATE =
            "NOT EXISTS (SELECT 1 FROM torrent t WHERE t.id = torrent_id AND t.private_torrent IS TRUE)";

    @Autowired
    private CareerIngestionService careerIngestionService;
    @Autowired
    private HomepageIpFlagService ipFlagService;
    @Autowired
    private HomepageStatisticsRefreshService homepageStatisticsRefreshService;
    private static final Set<String> SORTABLE_FIELDS = SwarmTrackerMapper.SqlSortOrder.ALLOWED_COLUMNS;
    private static final long DEFERRED_TIME_INDEX_GUARD_MAX_TOTAL = 2_000_000L;
    private static final long DEFERRED_TIME_INDEX_GUARD_OFFSET_THRESHOLD = 1_000L;
    @Autowired
    private ITorrentService torrentService;

    @Autowired
    private IUserappsArchivedStatisticService userappsArchivedStatisticService;
    @Autowired
    private PlatformTransactionManager platformTransactionManager;
    @Autowired
    private IPDBManager geoIPManager;
    @Autowired
    private PointAwardContext pointAwardContext;
    @Autowired
    private SwarmTrafficDeltaMapper swarmTrafficDeltaMapper;
    @Autowired
    private BtnRuntimeConfigService btnConfigService;
    @Autowired
    private BatchDeleteExecutor batchDeleteExecutor;
    @Autowired
    private DataRetentionRuleService retentionRuleService;
    @Autowired
    private DataRetentionCleanupExecutor retentionCleanupExecutor;
    @Autowired(required = false)
    private SwarmIngestionEventBus swarmIngestionEventBus;


    @MonitoredScheduledTask(
            id = "swarm-data-retention",
            group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.swarm-data-retention.name",
            descriptionKey = "admin.tasks.items.swarm-data-retention.description",
            expression = "${sparkle.ping.sync-swarm.data-retention-cron}"
    )
    public void cronDataRetentionCleanup() {
        log.info("Performing scheduled cleanup of expired swarm tracker data...");
        long dataRetentionTime = btnConfigService.longValue(
                "syncSwarm",
                "dataRetentionTime"
        );
        List<RetentionRuleView> enabledRules = retentionRuleService.listEnabled(TargetType.SWARM_TRACKER);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime globalCutoff = now.minus(dataRetentionTime, ChronoUnit.MILLIS);

        var result = batchDeleteExecutor.execute("swarm-data-retention", ctx -> {
            if (!enabledRules.isEmpty()) {
                retentionCleanupExecutor.executeRules(TargetType.SWARM_TRACKER, enabledRules, now, ctx);
            }
            if (!ctx.canContinue()) {
                return;
            }
            List<FilterNode> longerRules = enabledRules.stream()
                    .filter(rule -> rule.retentionMs() > dataRetentionTime)
                    .map(RetentionRuleView::filterExpression)
                    .toList();
            var globalPredicate = longerRules.isEmpty()
                    ? RetentionFilterCompiler.CompiledPredicate.all()
                    : RetentionFilterCompiler.compileWithExclusions(
                            TargetType.SWARM_TRACKER,
                            FilterNode.matchAll(),
                            longerRules
                    );
            if (!globalPredicate.matchNone()) {
                retentionCleanupExecutor.executeSwarmTrackerCleanup(
                        globalCutoff,
                        globalPredicate,
                        ctx
                );
            }
        });
        if (result.alreadyRunning()) {
            MonitoredTaskOutcome.skipped("Swarm data retention cleanup is already running");
            return;
        }
        if (result.totalDeleted() == 0) {
            MonitoredTaskOutcome.skipped("No expired swarm tracker records");
            return;
        }
        log.info("Completed scheduled cleanup. Total expired swarm tracker records deleted: {} across {} batches (timeLimitReached={}, interrupted={})",
                result.totalDeleted(), result.batchesExecuted(), result.timeLimitReached(), result.interrupted());
    }
//
//    private void processBatch(Map<Long, SwarmStatAccumulator> statsMap, List<Long> pendingDelete) {
//        if (statsMap.isEmpty() && pendingDelete.isEmpty()) {
//            return;
//        }
//
//        DefaultTransactionDefinition def = new DefaultTransactionDefinition();
//        def.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
//        TransactionStatus status = platformTransactionManager.getTransaction(def);
//
//        try {
//            OffsetDateTime now = OffsetDateTime.now();
//            // Update aggregated statistics
//            for (Map.Entry<Long, SwarmStatAccumulator> entry : statsMap.entrySet()) {
//                SwarmStatAccumulator stat = entry.getValue();
//                userappsArchivedStatisticService.updateArchivedStatistic(
//                        entry.getKey(),
//                        stat.toPeerTraffic,
//                        stat.fromPeerTraffic,
//                        0,
//                        stat.count,
//                        now
//                );
//            }
//
//            // Delete processed records
//            if (!pendingDelete.isEmpty()) {
//                baseMapper.deleteByIds(pendingDelete);
//            }
//
//            platformTransactionManager.commit(status);
//
//            // Clear batch containers
//            statsMap.clear();
//            pendingDelete.clear();
//        } catch (Exception e) {
//            if (!status.isCompleted()) {
//                platformTransactionManager.rollback(status);
//            }
//            throw new RuntimeException("Error processing batch during cleanup", e);
//        }
//    }

    private static class SwarmStatAccumulator {
        long toPeerTraffic = 0;
        long fromPeerTraffic = 0;
        long count = 0;

        void accumulate(SwarmTracker swarm) {
            if (swarm.getToPeerTraffic() != null) {
                this.toPeerTraffic += swarm.getToPeerTraffic();
            }
            if (swarm.getFromPeerTraffic() != null) {
                this.fromPeerTraffic += swarm.getFromPeerTraffic();
            }
            this.count++;
        }
    }


    @Override
    public void syncSwarm(long userAppId, long userId, @NotNull List<BtnSwarm> swarms) {
        var nowTime = OffsetDateTime.now();
        // 使用 Map 进行内存去重，key 为 userapps_id, user_downloader, torrent_id, peer_ip, peer_port
        Map<SwarmKey, SwarmTracker> swarmMap = new HashMap<>();
        Map<Long, TorrentRegistration> torrents = new HashMap<>();
        List<SwarmTracker> observations = homepageStatisticsRefreshService.isIpFlagsEnabled()
                ? new ArrayList<>() : null;

        List<BtnSwarm> validSwarms = new ArrayList<>(swarms.size());
        List<ITorrentService.TorrentSpec> torrentSpecs = new ArrayList<>(swarms.size());
        for (BtnSwarm swarm : swarms) {
            var lastSeenTime = swarm.getLastTimeSeen()
                    .toLocalDateTime()
                    .atOffset(ZoneOffset.UTC);
            if (lastSeenTime.isAfter(nowTime.plusHours(1))
                    || lastSeenTime.isBefore(nowTime.minusDays(7))) {
                log.debug("Ignoring swarm entry with out-of-range lastSeenTime: {}",
                        lastSeenTime);
                continue;
            }
            if (swarm.getFromPeerTraffic() <= 0
                    && swarm.getToPeerTraffic() <= 0
                    && swarm.getFromPeerTrafficOffset() <= 0
                    && swarm.getToPeerTrafficOffset() <= 0) {
                continue;
            }
            validSwarms.add(swarm);
            torrentSpecs.add(new ITorrentService.TorrentSpec(
                    swarm.getTorrentIdentifier(),
                    swarm.getTorrentSize(),
                    swarm.getTorrentIsPrivate(),
                    null,
                    null
            ));
        }

        if (validSwarms.isEmpty()) {
            return;
        }

        Map<String, TorrentRegistration> resolvedTorrents = torrentService.getOrCreateTorrents(torrentSpecs);
        for (BtnSwarm swarm : validSwarms) {
            var lastSeenTime = swarm.getLastTimeSeen()
                    .toLocalDateTime()
                    .atOffset(ZoneOffset.UTC);
            TorrentRegistration registration = resolvedTorrents.get(swarm.getTorrentIdentifier());
            if (registration == null) {
                continue;
            }
            long torrentId = registration.id();
            torrents.put(torrentId, registration);
            InetAddress peerIp = InetAddress.ofLiteral(swarm.getPeerIp());

            SwarmKey key = new SwarmKey(
                    userAppId,
                    swarm.getDownloader(),
                    torrentId,
                    peerIp,
                    swarm.getPort()
            );
            SwarmTracker tracker = new SwarmTracker()
                    .setUserappsId(userAppId)
                    .setUserDownloader(swarm.getDownloader())
                    .setUserProgress(swarm.getDownloaderProgress())
                    .setTorrentId(torrentId)
                    .setPeerIp(peerIp)
                    .setPeerPort(swarm.getPort())
                    .setPeerId(swarm.getPeerId())
                    .setPeerClientName(swarm.getClientName())
                    .setPeerProgress(swarm.getPeerProgress())
                    .setFromPeerTraffic(swarm.getFromPeerTraffic())
                    .setToPeerTraffic(swarm.getToPeerTraffic())
                    .setFromPeerTrafficOffset(swarm.getFromPeerTrafficOffset())
                    .setToPeerTrafficOffset(swarm.getToPeerTrafficOffset())
                    .setFlags(swarm.getPeerLastFlags())
                    .setFirstTimeSeen(swarm.getFirstTimeSeen().toLocalDateTime().atOffset(ZoneOffset.UTC))
                    .setLastTimeSeen(lastSeenTime)
                    .setPeerGeoip(StoredPeerGeoIp.from(geoIPManager.queryIPDB(peerIp).geoData().get()))
                    .setExtensions(swarm.getExtensions());
            // Preserve flags and dates from all accepted observations before keeping the latest swarm row.
            if (observations != null) {
                observations.add(tracker);
            }
            // 如果已存在相同键，比较 lastTimeSeen，保留最新的
            swarmMap.merge(key, tracker, (existing, newTracker) ->
                    newTracker.getLastTimeSeen().isAfter(existing.getLastTimeSeen()) ? newTracker : existing
            );
        }

        if (swarmMap.isEmpty()) {
            return;
        }

        var orderedRows = new ArrayList<>(swarmMap.values());
        orderedRows.sort(java.util.Comparator.comparingLong(SwarmTracker::getUserappsId)
                .thenComparing(SwarmTracker::getUserDownloader)
                .thenComparingLong(SwarmTracker::getTorrentId)
                .thenComparing(row -> row.getPeerIp().getHostAddress())
                .thenComparingInt(SwarmTracker::getPeerPort));
        var careerReport = careerIngestionService.prepareSwarm(userId, orderedRows);
        Map<Long, TrafficDeltaAccumulator> trafficByTorrent = new HashMap<>();
        for (SwarmTracker tracker : swarmMap.values()) {
            TrafficDeltaAccumulator accumulator = trafficByTorrent.computeIfAbsent(
                    tracker.getTorrentId(),
                    ignored -> new TrafficDeltaAccumulator(
                            torrents.getOrDefault(
                                    tracker.getTorrentId(),
                                    new TorrentRegistration(tracker.getTorrentId(), 0)
                            ).size()
                    )
            );
            accumulator.add(
                    Math.max(0, tracker.getToPeerTrafficOffset()),
                    Math.max(0, tracker.getFromPeerTrafficOffset())
            );
        }
        List<SwarmTrafficDelta> deltas = trafficByTorrent.entrySet().stream()
                .filter(entry -> entry.getValue().uploadBytes > 0
                        || entry.getValue().downloadBytes > 0)
                .map(entry -> new SwarmTrafficDelta()
                        .setOccurredAt(nowTime)
                        .setUserId(userId)
                        .setUserappId(userAppId)
                        .setTorrentId(entry.getKey())
                        .setTorrentSize(entry.getValue().torrentSize)
                        .setUploadBytes(entry.getValue().uploadBytes)
                        .setDownloadBytes(entry.getValue().downloadBytes))
                .toList();

        new TransactionTemplate(platformTransactionManager).executeWithoutResult(status -> {
            baseMapper.batchUpsert(orderedRows);
            careerIngestionService.swarmBatch(careerReport);
            if (!deltas.isEmpty()) {
                swarmTrafficDeltaMapper.batchInsert(deltas);
            }
            if (observations != null) {
                ipFlagService.observe(observations);
            }
        });
        careerIngestionService.markSwarmCommitted(careerReport);
        pointAwardContext.recordConfigured(userId, PointCategory.SWARM_TRACKER, orderedRows.size(), 0);
        if (swarmIngestionEventBus != null) {
            swarmIngestionEventBus.dispatchAsync(userAppId, userId, orderedRows);
        }
    }

    /**
     * Composite key for deduplication based on userapps_id, user_downloader, torrent_id, peer_ip, peer_port
     */
    private record SwarmKey(
            long userappsId,
            String userDownloader,
            long torrentId,
            InetAddress peerIp,
            int peerPort
    ) {
    }

    private static final class TrafficDeltaAccumulator {
        private final long torrentSize;
        private long uploadBytes;
        private long downloadBytes;

        private TrafficDeltaAccumulator(long torrentSize) {
            this.torrentSize = torrentSize;
        }

        private void add(long upload, long download) {
            uploadBytes = safeAdd(uploadBytes, upload);
            downloadBytes = safeAdd(downloadBytes, download);
        }

        private static long safeAdd(long first, long second) {
            return first > Long.MAX_VALUE - second ? Long.MAX_VALUE : first + second;
        }
    }


    @Override
    public @NotNull IPage<SwarmTracker> fetchSwarmTrackersAfter(@NotNull OffsetDateTime afterTime, @Nullable String peerIp, @Nullable Long torrentId, @NotNull Page<SwarmTracker> page, boolean includePrivate) {
        QueryWrapper<SwarmTracker> wrapper = new QueryWrapper<SwarmTracker>()
                .apply(!includePrivate, HIDE_PRIVATE)
                .eq(torrentId != null, "torrent_id", torrentId)
                .ge("last_time_seen", afterTime)
                .orderByDesc("last_time_seen");

        // Peer IP filter - supports both single IP and CIDR notation using <<= operator
        if (peerIp != null && !peerIp.isBlank()) {
            wrapper.apply("peer_ip <<= {0}::inet", peerIp.trim());
            page.setOptimizeCountSql(false); // workarond for c.b.m.e.p.i.PaginationInnerInterceptor   : optimize this sql to a count sql has exception, sql:"SELECT  id,userapps_id,user_downloader,torrent_id,peer_ip,peer_port,peer_id,peer_client_name,peer_progress,from_peer_traffic,to_peer_traffic,from_peer_traffic_offset,to_peer_traffic_offset,flags,first_time_seen,last_time_seen,user_progress  FROM swarm_tracker      WHERE  (last_time_seen >= ? AND peer_ip <<= ?::inet) ORDER BY last_time_seen DESC", exception java.util.concurrent.ExecutionException: net.sf.jsqlparser.parser.ParseException: Encountered unexpected token: "<<" "<<" at line 1, column 306. Was expecting one of: ")"
            page.setOptimizeJoinOfCountSql(false);
        }


        return this.baseMapper.selectPage(page, wrapper);
    }

    @Override
    public PeerConcurrency countPeerConcurrency(@NotNull OffsetDateTime afterTime, @NotNull String peerIp, boolean includePrivate) {
        return this.baseMapper.countPeerConcurrency(afterTime, peerIp, includePrivate);
    }

    @Override
    public @NotNull PeerTrafficSummaryResultDto sumPeerIpTraffic(@NotNull OffsetDateTime afterTimestamp, @NotNull String peerIp, boolean includePrivate) {
        return this.baseMapper.sumPeerIpTraffic(afterTimestamp, peerIp, includePrivate);
    }

//    @Scheduled(cron = "${sparkle.ping.sync-swarm.cleanup-cron}")
//    @Transactional
//    public void deleteOldData() {
//        var deleted = this.baseMapper.delete(new QueryWrapper<SwarmTracker>()
//                .le("last_time_seen", OffsetDateTime.now().minusSeconds(deleteBefore / 1000)));
//        if (deleted > 0) {
//            log.info("Deleted {} expired swarms", deleted);
//        }
//    }

    @Override
    public @NotNull IPage<SwarmTracker> querySwarmTracker(@NotNull SwarmTrackerQueryDto query,
                                                         @Nullable Long resolvedInfoHashId,
                                                         @NotNull Page<SwarmTracker> page) {
        if (usesPeerIdPrefixFilter(query)) {
            return querySwarmTrackerWithDeferredIds(query, resolvedInfoHashId, page);
        }
        var wrapper = buildSortedQuery(query, resolvedInfoHashId);
        page.setSearchCount(!wrapper.isEmptyOfNormal());
        wrapper.apply(visibility == null || !visibility.currentViewer(), HIDE_PRIVATE);
        if (query.getPeerIp() != null && !query.getPeerIp().isBlank()) {
            // PostgreSQL's network containment operator is unsupported by the count optimizer.
            page.setOptimizeCountSql(false);
        }
        return this.baseMapper.selectPage(page, wrapper);
    }

    private IPage<SwarmTracker> querySwarmTrackerWithDeferredIds(SwarmTrackerQueryDto query,
                                                                 @Nullable Long resolvedInfoHashId,
                                                                 Page<SwarmTracker> page) {
        var filterWrapper = buildFilterWrapper(query, resolvedInfoHashId);
        filterWrapper.apply(visibility == null || !visibility.currentViewer(), HIDE_PRIVATE);
        String sortColumn = resolveSortField(query);
        boolean descending = isDescending(query);
        long total = this.baseMapper.countByFilter(filterWrapper);
        page.setSearchCount(true);
        page.setTotal(total);
        long offset = Math.max(0L, (page.getCurrent() - 1L) * page.getSize());
        if (total <= 0L || offset >= total) {
            page.setRecords(List.of());
            return page;
        }
        boolean guardTimestampIndex = total <= DEFERRED_TIME_INDEX_GUARD_MAX_TOTAL
                || offset >= DEFERRED_TIME_INDEX_GUARD_OFFSET_THRESHOLD;
        var sortOrder = new SwarmTrackerMapper.SqlSortOrder(sortColumn, descending, guardTimestampIndex);
        page.setRecords(this.baseMapper.selectPageByDeferredIds(filterWrapper, sortOrder, page.getSize(), offset));
        return page;
    }

    private static boolean usesPeerIdPrefixFilter(SwarmTrackerQueryDto query) {
        return query.getPeerId() != null
                && !query.getPeerId().isBlank()
                && query.getPeerIdMatchMode() == PREFIX;
    }

    private static String resolveSortField(SwarmTrackerQueryDto query) {
        String sortBy = query.getSortBy();
        return sortBy != null && SORTABLE_FIELDS.contains(sortBy) ? sortBy : "last_time_seen";
    }

    private static boolean isDescending(SwarmTrackerQueryDto query) {
        String sortOrder = query.getSortOrder();
        String order = (sortOrder != null && !sortOrder.isBlank()) ? sortOrder : "desc";
        return "desc".equalsIgnoreCase(order);
    }

    public static QueryWrapper<SwarmTracker> buildQuery(SwarmTrackerQueryDto query, Long resolvedInfoHashId) {
        return buildQuery(query, resolvedInfoHashId, false);
    }

    public static QueryWrapper<SwarmTracker> buildQuery(SwarmTrackerQueryDto query, Long resolvedInfoHashId,
                                                        boolean includePrivate) {
        return buildSortedQuery(query, resolvedInfoHashId).apply(!includePrivate, HIDE_PRIVATE);
    }

    private static QueryWrapper<SwarmTracker> buildSortedQuery(SwarmTrackerQueryDto query, Long resolvedInfoHashId) {
        var wrapper = buildFilterWrapper(query, resolvedInfoHashId);
        String sort = resolveSortField(query);
        if (isDescending(query)) {
            wrapper.orderByDesc(sort);
        } else {
            wrapper.orderByAsc(sort);
        }
        return wrapper;
    }

    private static QueryWrapper<SwarmTracker> buildFilterWrapper(SwarmTrackerQueryDto query, Long resolvedInfoHashId) {
        var wrapper = new QueryWrapper<SwarmTracker>();
        PeerRecordFilters.address(wrapper, query.getPeerIp(), query.getPeerPort(), query.getTorrentId());
        GeoIpPredicates.apply(wrapper, query.getGeoIp());
        wrapper.eq(resolvedInfoHashId != null, "torrent_id", resolvedInfoHashId);
        Text.PEER_ID.matchPatternPrefixRange(wrapper, query.getPeerId(), query.getPeerIdMatchMode(), CONTAINS);
        Text.CLIENT_NAME.match(wrapper, query.getPeerClientName(), query.getPeerClientNameMatchMode(), CONTAINS);
        Text.FLAGS.match(wrapper, query.getFlags(), null, CONTAINS);
        progress(wrapper, "peer_progress", query.getPeerProgress(), query.getPeerProgressMin(), query.getPeerProgressMax());
        progress(wrapper, "user_progress", query.getUserProgress(), query.getUserProgressMin(), query.getUserProgressMax());
        if ((query.getFromPeerTraffic() != null && query.getFromPeerTraffic() < 0)
                || (query.getToPeerTraffic() != null && query.getToPeerTraffic() < 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "peer_filter_number_invalid");
        }
        wrapper.ge(query.getFromPeerTraffic() != null, "from_peer_traffic", query.getFromPeerTraffic())
                .ge(query.getToPeerTraffic() != null, "to_peer_traffic", query.getToPeerTraffic());
        observed(wrapper, "first_time_seen", query.getFirstTimeSeenAfter(), query.getFirstTimeSeenBefore());
        observed(wrapper, "last_time_seen", query.getLastTimeSeenAfter(), query.getLastTimeSeenBefore());
        return wrapper;
    }

    @Override
    public @Nullable UserSwarmStatisticTrafficResult fetchSwarmTrackerByIpInTimeRange(@NotNull String ip, @NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt) {
        return this.baseMapper.fetchSwarmTrackerByIpInTimeRange(ip, startAt, endAt);
    }

    @Override
    public @Nullable UserSwarmStatisticTrafficResult fetchSwarmTrackerByUserAppsInTimeRange(long userAppId, @NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt) {
        return this.baseMapper.fetchSwarmTrackerByUserAppsInTimeRange(userAppId, startAt, endAt);
    }

    @Override
    public long estimateCountAll() {
        return this.baseMapper.estimateCountAll();
    }

    @Override
    public @NotNull UniversalCountDto countTimeStatistics(){
        return this.baseMapper.countTimeStatistics();
    }

    // A displayed hundredth of a percent covers a half-open interval of stored fractions.
    private static final BigDecimal HALF_STEP = new BigDecimal("0.00005");

    private static void progress(QueryWrapper<SwarmTracker> wrapper, String column, Double exact, Double min, Double max) {
        if (invalidProgress(exact) || invalidProgress(min) || invalidProgress(max) || (min != null && max != null && min > max)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "peer_filter_range_invalid");
        }
        wrapper.eq(exact != null, column, exact);
        if (min != null) {
            var lower = BigDecimal.valueOf(min).setScale(4, RoundingMode.HALF_UP).subtract(HALF_STEP);
            wrapper.ge(column, lower.max(BigDecimal.ZERO).doubleValue());
        }
        if (max != null) {
            var upper = BigDecimal.valueOf(max).setScale(4, RoundingMode.HALF_UP).add(HALF_STEP);
            if (upper.compareTo(BigDecimal.ONE) > 0) {
                wrapper.le(column, 1.0);
            } else {
                wrapper.lt(column, upper.doubleValue());
            }
        }
    }

    private static boolean invalidProgress(Double value) {
        return value != null && (!Double.isFinite(value) || value < 0 || value > 1);
    }

    private static void observed(QueryWrapper<SwarmTracker> wrapper, String column, String after, String before) {
        try {
            OffsetDateTime from = after == null || after.isBlank() ? null : OffsetDateTime.parse(after.strip());
            OffsetDateTime to = before == null || before.isBlank() ? null : OffsetDateTime.parse(before.strip());
            if (from != null && to != null && from.isAfter(to)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "peer_filter_range_invalid");
            }
            wrapper.ge(from != null, column, from).le(to != null, column, to);
        } catch (DateTimeParseException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "peer_filter_time_invalid");
        }
    }

}
