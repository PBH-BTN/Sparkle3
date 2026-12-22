package com.ghostchu.btn.sparkle.service;

import java.time.OffsetDateTime;
import java.util.List;

import com.ghostchu.btn.sparkle.mapper.customresult.UserSwarmStatisticTrafficResult;
import com.ghostchu.btn.sparkle.service.dto.PeerConcurrency;
import com.ghostchu.btn.sparkle.service.dto.UniversalCountDto;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnSwarm;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerQueryDto;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.service.dto.PeerTrafficSummaryResultDto;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface ISwarmTrackerService extends IService<SwarmTracker> {

    void syncSwarm(long userAppId, long userId, @NotNull List<BtnSwarm> swarms);

    @NotNull IPage<SwarmTracker> fetchSwarmTrackersAfter(@NotNull OffsetDateTime afterTime, @Nullable String peerIp, @Nullable Long torrentId, @NotNull Page<SwarmTracker> page, boolean includePrivate);

    PeerConcurrency countPeerConcurrency(@NotNull OffsetDateTime afterTime, @NotNull String peerIp, boolean includePrivate);

    @Nullable PeerTrafficSummaryResultDto sumPeerIpTraffic(@NotNull OffsetDateTime afterTimestamp, @NotNull String peerIp, boolean includePrivate);

    @NotNull IPage<SwarmTracker> querySwarmTracker(@NotNull SwarmTrackerQueryDto query,
                                                   @Nullable Long resolvedInfoHashId,
                                                   @NotNull Page<SwarmTracker> page);

    @Nullable UserSwarmStatisticTrafficResult fetchSwarmTrackerByIpInTimeRange(@NotNull String ip, @NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt);
    @Nullable UserSwarmStatisticTrafficResult fetchSwarmTrackerByUserAppsInTimeRange(long userAppId, @NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt);

    long estimateCountAll();

    @NotNull UniversalCountDto countTimeStatistics();
}
