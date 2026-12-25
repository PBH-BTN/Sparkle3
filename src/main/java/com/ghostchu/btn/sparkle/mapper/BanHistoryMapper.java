package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.service.dto.PeerTrafficSummaryResultDto;
import com.ghostchu.btn.sparkle.service.dto.UniversalCountDto;
import org.apache.ibatis.annotations.Param;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * <p>
 * Mapper 接口
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface BanHistoryMapper extends BaseMapper<BanHistory> {

    int batchInsert(@Param("list") @NotNull List<BanHistory> list);

    @Nullable
    PeerTrafficSummaryResultDto sumPeerIpTraffic(@NotNull OffsetDateTime afterTimestamp, @NotNull String peerIp);

    long countPeerTorrents(@Param("afterTimestamp") OffsetDateTime afterTimestamp, @Param("peerIp") String peerIp, @Param("includePrivate") boolean includePrivate);

    record NetworkCount(String network, int version, long bans, String geo, String sample) {}

    void rankNetworks(@Param("ew") com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<BanHistory> filters,
                      @Param("ipv4Prefix") int ipv4Prefix,
                      @Param("ipv6Prefix") int ipv6Prefix,
                      org.apache.ibatis.session.ResultHandler<NetworkCount> handler);

    long estimateCountAll();

    @NotNull
    UniversalCountDto countTimeStatistics();
}
