package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.AnalyseRule;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseByModuleResult;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseConcurrentDownloadResult;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseMassDownloadResult;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseOverDownloadedCandidate;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseOverDownloadedResult;
import com.ghostchu.btn.sparkle.mapper.customresult.AnalyseIPAndIdentityResult;
import org.apache.ibatis.cursor.Cursor;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.annotations.Param;
import org.jetbrains.annotations.NotNull;

import java.math.BigInteger;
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
public interface AnalyseRuleMapper extends BaseMapper<AnalyseRule> {
    String setLocalWorkMem(@Param("workMem") @NotNull String workMem);

    @NotNull
    Cursor<AnalyseByModuleResult> analyseByModule(@NotNull OffsetDateTime afterTimestamp, @NotNull List<String> moduleName);

    @NotNull
    Cursor<AnalyseOverDownloadedResult> analyseOverDownloaded(@NotNull OffsetDateTime afterTimestamp);

    void analyseOverDownloadedWithHandler(@NotNull OffsetDateTime afterTimestamp, ResultHandler<AnalyseOverDownloadedResult> handler);

    @NotNull
    List<AnalyseOverDownloadedCandidate> analyseOverDownloadedCandidates(
            @Param("afterTimestamp") @NotNull OffsetDateTime afterTimestamp,
            @Param("thresholdTraffic") long thresholdTraffic
    );

    AnalyseOverDownloadedResult analyseOverDownloadedByCandidate(
            @Param("peerIpCidr") @NotNull String peerIpCidr,
            @Param("startIp") @NotNull String startIp,
            @Param("endIp") @NotNull String endIp,
            @Param("torrentId") long torrentId,
            @Param("afterTimestamp") @NotNull OffsetDateTime afterTimestamp,
            @Param("thresholdTraffic") long thresholdTraffic,
            @Param("thresholdRatio") double thresholdRatio
    );

    void analyseOverDownloadedFromMaterializedViewWithHandler(@NotNull OffsetDateTime afterTimestamp, ResultHandler<AnalyseOverDownloadedResult> handler);

    void refreshOverDownloadMaterializedView();

    @NotNull
    Cursor<AnalyseConcurrentDownloadResult> analyseConcurrentDownload(@NotNull OffsetDateTime afterTimestamp);

    @NotNull
    List<String> analyseConcurrentDownloadCandidates(
            @Param("afterTimestamp") @NotNull OffsetDateTime afterTimestamp,
            @Param("thresholdConcurrent") long thresholdConcurrent
    );

    AnalyseConcurrentDownloadResult analyseConcurrentDownloadByRange(
            @Param("peerIpCidr") @NotNull String peerIpCidr,
            @Param("startIp") @NotNull String startIp,
            @Param("endIp") @NotNull String endIp,
            @Param("afterTimestamp") @NotNull OffsetDateTime afterTimestamp,
            @Param("thresholdConcurrent") long thresholdConcurrent,
            @Param("thresholdUserapps") long thresholdUserapps
    );

    @NotNull
    List<String> analyseMassDownloadCandidates(
            @Param("afterTimestamp") @NotNull OffsetDateTime afterTimestamp,
            @Param("beforeTimestamp") @NotNull OffsetDateTime beforeTimestamp,
            @Param("ipv4Prefix") int ipv4Prefix,
            @Param("ipv6Prefix") int ipv6Prefix,
            @Param("thresholdDownload") @NotNull BigInteger thresholdDownload
    );

    AnalyseMassDownloadResult analyseMassDownloadByRange(
            @Param("peerIpCidr") @NotNull String peerIpCidr,
            @Param("startIp") @NotNull String startIp,
            @Param("endIp") @NotNull String endIp,
            @Param("afterTimestamp") @NotNull OffsetDateTime afterTimestamp,
            @Param("beforeTimestamp") @NotNull OffsetDateTime beforeTimestamp,
            @Param("thresholdDownload") @NotNull BigInteger thresholdDownload
    );

    @NotNull
    Cursor<AnalyseIPAndIdentityResult> analyseRandomIdentityBanHistory(@NotNull OffsetDateTime afterTimestamp);

    @NotNull
    Cursor<AnalyseIPAndIdentityResult> analyseRandomIdentitySwarmTracker(@NotNull OffsetDateTime afterTimestamp);

    @NotNull
    Cursor<AnalyseIPAndIdentityResult> analyseRain000IdentityBanHistory(@NotNull OffsetDateTime afterTimestamp);

    @NotNull
    Cursor<AnalyseIPAndIdentityResult> analyseRain000IdentitySwarmTracker(@NotNull OffsetDateTime afterTimestamp);

    @NotNull
    Cursor<AnalyseIPAndIdentityResult> analyseGopeeddevIdentityBanHistory(@NotNull OffsetDateTime afterTimestamp);

    @NotNull
    Cursor<AnalyseIPAndIdentityResult> analyseGopeeddevIdentitySwarmTracker(@NotNull OffsetDateTime afterTimestamp);

    @NotNull
    Cursor<String> analyseDatacenterHighRiskBanHistory(@NotNull OffsetDateTime afterTimestamp);

    @NotNull
    Cursor<String> analyseDatacenterHighRiskSwarmTracker(@NotNull OffsetDateTime afterTimestamp);
}
