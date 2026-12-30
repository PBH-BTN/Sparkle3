package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.AbuseIpDbReportRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface AbuseIpDbReportRecordMapper extends BaseMapper<AbuseIpDbReportRecord> {
    record BanStatsRow(long banCount, long distinctApps, OffsetDateTime firstSeen, OffsetDateTime lastSeen) {
    }

    @Select("""
            SELECT COUNT(*) FROM abuseipdb_report_records
            WHERE ip = #{ip}
              AND status IN ('SUBMITTED', 'QUEUED')
              AND COALESCE(reported_at, created_at) >= #{since}
            """)
    long countActiveSince(@Param("ip") String ip, @Param("since") OffsetDateTime since);

    @Select("""
            SELECT COUNT(*) FROM abuseipdb_report_records
            WHERE status = 'SUBMITTED'
              AND reported_at >= #{since}
              AND policy_id IS NOT NULL
            """)
    long countAutoSubmittedSince(@Param("since") OffsetDateTime since);

    @Select("""
            SELECT text(m.subnet)
            FROM ip_tag_members m
            WHERE m.tag_id = #{tagId}
              AND (m.expires_at IS NULL OR m.expires_at > clock_timestamp())
              AND (
                  #{includeUserTags} = true
                  OR NOT EXISTS (
                      SELECT 1 FROM ip_tag_user_submissions s
                      WHERE s.tag_id = m.tag_id
                        AND s.subnet = m.subnet
                        AND s.status = 'APPROVED'
                  )
              )
            ORDER BY m.subnet
            LIMIT #{limit}
            """)
    List<String> selectTagManualSubnets(
            @Param("tagId") long tagId,
            @Param("includeUserTags") boolean includeUserTags,
            @Param("limit") int limit
    );

    @Select("""
            SELECT DISTINCT text(m.subnet)
            FROM ip_tag_subscription_members m
            JOIN ip_tag_subscriptions s ON s.id = m.subscription_id
            WHERE s.tag_id = #{tagId}
            LIMIT #{limit}
            """)
    List<String> selectTagSubscriptionSubnets(@Param("tagId") long tagId, @Param("limit") int limit);

    @Select("""
            SELECT t.id FROM ip_tags t
            WHERE t.approved = true AND t.category_id = #{categoryId}
            ORDER BY t.id
            """)
    List<Long> selectApprovedTagIdsByCategory(@Param("categoryId") long categoryId);

    @Select("""
            SELECT DISTINCT category FROM rules
            WHERE type IN ('ip_denylist', 'ip_tag')
              AND category IS NOT NULL AND category <> ''
            ORDER BY category
            """)
    List<String> selectRuleCategories();

    @Select("""
            SELECT host(peer_ip)
            FROM ban_history
            WHERE peer_ip <<= #{cidr}::inet
              AND populate_time >= #{since}
            GROUP BY peer_ip
            ORDER BY COUNT(*) DESC, MAX(populate_time) DESC
            LIMIT #{limit}
            """)
    List<String> selectHitIpsInCidr(
            @Param("cidr") String cidr,
            @Param("since") OffsetDateTime since,
            @Param("limit") int limit
    );

    @Select("""
            SELECT COUNT(*) AS banCount,
                   COUNT(DISTINCT user_application) AS distinctApps,
                   MIN(populate_time) AS firstSeen,
                   MAX(populate_time) AS lastSeen
            FROM ban_history
            WHERE peer_ip = #{ip}::inet
              AND populate_time >= #{since}
            """)
    BanStatsRow queryBanStatsForIp(@Param("ip") String ip, @Param("since") OffsetDateTime since);

    @Select("""
            SELECT module_name FROM ban_history
            WHERE peer_ip = #{ip}::inet
              AND populate_time >= #{since}
              AND module_name IS NOT NULL AND module_name <> ''
            GROUP BY module_name
            ORDER BY COUNT(*) DESC
            LIMIT 3
            """)
    List<String> queryTopModulesForIp(@Param("ip") String ip, @Param("since") OffsetDateTime since);

    @Select("""
            SELECT peer_client_name FROM ban_history
            WHERE peer_ip = #{ip}::inet
              AND populate_time >= #{since}
              AND peer_client_name IS NOT NULL AND peer_client_name <> ''
            GROUP BY peer_client_name
            ORDER BY COUNT(*) DESC
            LIMIT 3
            """)
    List<String> queryTopClientsForIp(@Param("ip") String ip, @Param("since") OffsetDateTime since);
}
