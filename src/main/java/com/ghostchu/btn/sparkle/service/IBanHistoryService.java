package com.ghostchu.btn.sparkle.service;

import io.swagger.v3.oas.annotations.media.Schema;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnBan;
import com.ghostchu.btn.sparkle.controller.ui.banhistory.dto.BanHistoryQueryDto;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.service.dto.PeerTrafficSummaryResultDto;
import com.ghostchu.btn.sparkle.service.dto.UniversalCountDto;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * <p>
 * 服务类
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface IBanHistoryService extends IService<BanHistory> {

    void syncBanHistory(
            @NotNull String submitterIp,
            long userAppId,
            long userId,
            @NotNull List<BtnBan> bans
    );

    @NotNull IPage<BanHistory> fetchBanHistory(@NotNull OffsetDateTime afterTime, @Nullable String peerIp, @Nullable Long torrentId, @Nullable List<String> moduleNames, @NotNull Page<BanHistory> page);

    @Nullable PeerTrafficSummaryResultDto sumPeerIpTraffic(@NotNull OffsetDateTime afterTimestamp, @NotNull String peerIp);

    long countPeerTorrents(@NotNull OffsetDateTime afterTimestamp, @NotNull String peerIp, boolean includePrivate);
    
    /**
     * Query ban history with advanced filters and pagination
     * @param queryDto Query parameters
     * @return Paginated ban history records
     */
    @NotNull QueryResult queryBanHistory(@NotNull BanHistoryQueryDto queryDto);

    record TimeRange(
            @Schema(description = "Populate Time Start as an ISO 8601 date-time.")
            OffsetDateTime populateTimeStart,
            @Schema(description = "Populate Time End as an ISO 8601 date-time.")
            OffsetDateTime populateTimeEnd
        ) {
    }

    record QueryResult(IPage<BanHistory> page, TimeRange appliedFilters) {
    }
    
    /**
     * Get distinct module names for dropdown selection
     * @return List of distinct module names
     */
    @NotNull List<String> getDistinctModuleNames();

    long estimateCountAll();

    @NotNull UniversalCountDto countTimeStatistics();
}
