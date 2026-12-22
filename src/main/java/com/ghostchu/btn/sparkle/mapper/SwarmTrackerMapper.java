package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.entity.UserSwarmStatistic;
import com.ghostchu.btn.sparkle.mapper.customresult.UserSwarmStatisticTrafficResult;
import com.ghostchu.btn.sparkle.service.dto.PeerConcurrency;
import com.ghostchu.btn.sparkle.service.dto.PeerTrafficSummaryResultDto;
import com.ghostchu.btn.sparkle.service.dto.UniversalCountDto;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.cursor.Cursor;
import org.jetbrains.annotations.NotNull;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

/**
 * <p>
 * Mapper 接口
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface SwarmTrackerMapper extends BaseMapper<SwarmTracker> {
    @org.apache.ibatis.annotations.Delete("""
            WITH expired AS (
                SELECT ctid FROM swarm_tracker WHERE last_time_seen <= #{cutoff}
                LIMIT #{limit} FOR UPDATE SKIP LOCKED
            )
            DELETE FROM swarm_tracker s USING expired e WHERE s.ctid = e.ctid
            """)
    int deleteExpiredBatch(@Param("cutoff") java.time.OffsetDateTime cutoff, @Param("limit") int limit);

    void upsert(SwarmTracker swarm);

    void batchUpsert(List<SwarmTracker> swarms);

    PeerConcurrency countPeerConcurrency(@Param("afterTimestamp") OffsetDateTime afterTimestamp,
                                         @Param("peerIp") String peerIp, @Param("includePrivate") boolean includePrivate);

    @NotNull
    PeerTrafficSummaryResultDto sumPeerIpTraffic(@NotNull OffsetDateTime afterTimestamp, @NotNull String peerIp, @Param("includePrivate") boolean includePrivate);

    long countAll();

    @NotNull UserSwarmStatisticTrafficResult fetchSwarmTrackerByIpInTimeRange(@NotNull String peerIp, @NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt);

    @NotNull UserSwarmStatisticTrafficResult fetchSwarmTrackerByUserAppsInTimeRange(long userAppId, @NotNull OffsetDateTime startAt, @NotNull OffsetDateTime endAt);

    @NotNull
    Cursor<SwarmTracker> selectExpiredSwarmTracker(@NotNull OffsetDateTime expiredTime);

    long estimateCountAll();

    @NotNull UniversalCountDto countTimeStatistics();

    long countByFilter(@Param(Constants.WRAPPER) QueryWrapper<SwarmTracker> wrapper);

    List<SwarmTracker> selectPageByDeferredIds(@Param(Constants.WRAPPER) QueryWrapper<SwarmTracker> wrapper,
                                               @Param("sort") SqlSortOrder sort,
                                               @Param("limit") long limit,
                                               @Param("offset") long offset);

    /**
     * Validated sort specification for deferred-ID pagination queries. Only whitelisted
     * {@code swarm_tracker} column identifiers are accepted.
     */
    record SqlSortOrder(String column, boolean descending, boolean guardTimestampIndex) {
        public static final Set<String> ALLOWED_COLUMNS = Set.of(
                "torrent_id", "peer_ip", "peer_port", "peer_id", "peer_client_name",
                "peer_progress", "from_peer_traffic", "to_peer_traffic",
                "first_time_seen", "last_time_seen", "user_progress"
        );

        public SqlSortOrder {
            if (column == null || !ALLOWED_COLUMNS.contains(column)) {
                throw new IllegalArgumentException("Unsupported swarm_tracker sort column: " + column);
            }
        }

        public String getInnerOrderBy() {
            String dir = descending ? "DESC" : "ASC";
            String expr = guardTimestampIndex && ("last_time_seen".equals(column) || "first_time_seen".equals(column))
                    ? column + " + INTERVAL '0 seconds'"
                    : column;
            return expr + " " + dir + ", id " + dir;
        }

        public String getOuterOrderBy() {
            String dir = descending ? "DESC" : "ASC";
            return "s." + column + " " + dir + ", s.id " + dir;
        }
    }
}
