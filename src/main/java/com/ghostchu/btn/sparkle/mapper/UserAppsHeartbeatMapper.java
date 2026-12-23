package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.HeartbeatLookupModels.ApplicationMatch;
import com.ghostchu.btn.sparkle.controller.admin.dto.HeartbeatLookupModels.IpMatch;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserappsHeartbeat;
import org.apache.ibatis.annotations.Param;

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
public interface UserAppsHeartbeatMapper extends BaseMapper<UserappsHeartbeat> {

    int upsert(UserappsHeartbeat userappsHeartbeat);

    record HeartbeatIpCount(long appId, long ipCount, String application, long owner,
                            OffsetDateTime suspendedAt, OffsetDateTime unbanAt, String ipList) {}

    List<HeartbeatIpCount> scanExcessiveHeartbeatIps(
            @Param("startAt") OffsetDateTime startAt, @Param("endAt") OffsetDateTime endAt,
            @Param("threshold") long threshold, @Param("afterAppId") Long afterAppId, @Param("limit") int limit,
            @Param("lookbackMs") long lookbackMs, @Param("banDurationMs") long banDurationMs);

    User selectLatestUserInScope(@Param("peerIp") String peerIp, @Param("after") OffsetDateTime after);

    long countMatchingApplications(@Param("scope") String scope);

    List<ApplicationMatch> selectMatchingApplications(@Param("scope") String scope, @Param("offset") long offset,
                                                       @Param("limit") int limit);

    long countMatchingIps(@Param("appId") String appId);

    List<IpMatch> selectMatchingIps(@Param("appId") String appId, @Param("offset") long offset,
                                    @Param("limit") int limit);

    List<UserappsHeartbeat> selectActiveHeartbeatsBatch(
            @Param("startAt") OffsetDateTime startAt,
            @Param("endAt") OffsetDateTime endAt,
            @Param("afterId") Long afterId,
            @Param("limit") int limit
    );

    @org.apache.ibatis.annotations.Delete("""
            WITH expired AS (
                SELECT ctid FROM userapps_heartbeat WHERE last_seen_at <= #{cutoff}
                LIMIT #{limit} FOR UPDATE SKIP LOCKED
            )
            DELETE FROM userapps_heartbeat h USING expired e WHERE h.ctid = e.ctid
            """)
    int deleteExpiredBatch(@Param("cutoff") java.time.OffsetDateTime cutoff, @Param("limit") int limit);
}
