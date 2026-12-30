package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.service.impl.allowlist.AnalyseBtnBypassServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseDatacenterHighRiskServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseGopeedDevIdentityServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseMassDownloadServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseRain000IdentityServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseRandomIdentityServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseRuleConcurrentDownloadServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseRuleOverDownloadServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseRuleUnTrustVoteServiceImpl;
import com.ghostchu.btn.sparkle.service.GeoIpCityBlacklistService;
import com.ghostchu.btn.sparkle.service.GeoIpPermissiveService;
import com.ghostchu.btn.sparkle.service.PeerInsightsService;
import com.ghostchu.btn.sparkle.service.points.PointsDynamicService;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Service
public class AnalyseModuleExecutionService {
    private final Map<String, Runnable> runners = new LinkedHashMap<>();

    public AnalyseModuleExecutionService(
            AnalyseRuleUnTrustVoteServiceImpl untrustedVote,
            AnalyseRuleOverDownloadServiceImpl overDownload,
            AnalyseRuleConcurrentDownloadServiceImpl concurrentDownload,
            AnalyseMassDownloadServiceImpl massDownload,
            AnalyseRandomIdentityServiceImpl randomIdentity,
            AnalyseRain000IdentityServiceImpl rain000Identity,
            AnalyseGopeedDevIdentityServiceImpl gopeedDevIdentity,
            AnalyseDatacenterHighRiskServiceImpl datacenterHighRisk,
            GeoIpCityBlacklistService geoIpCityBlacklist,
            GeoIpPermissiveService geoIpPermissive,
            AnalyseBtnBypassServiceImpl btnBypass,
            BtnBypassConflictAlertService btnBypassConflictAlert,
            BtnAppGeoIpRiskService appGeoIpRisk,
            IpTagSubscriptions subscriptions,
            BtnReportVolumeService reportVolume,
            PointsDynamicService pointsDynamic,
            PeerInsightsService peerInsights,
            CareerDeduplicationService careerDeduplication,
            BanSubmissionGuard banSubmissionGuard,
            AdminMetricsService adminMetricsService
    ) {
        runners.put("untrusted-vote", untrustedVote::analyseUntrusted);
        runners.put("overdownload-analyse", overDownload::analyseOverDownload);
        runners.put("concurrent-download-analyse", concurrentDownload::analyseConcurrentDownload);
        runners.put("mass-download-monitor", massDownload::analyseMassDownload);
        runners.put("random-identity-analyse", randomIdentity::analyseRandomIdentity);
        runners.put("rain000-identity-analyse", rain000Identity::analyseRain000Identity);
        runners.put("gopeeddev-identity-analyse", gopeedDevIdentity::analyseGopeedDevIdentity);
        runners.put("datacenter-highrisk-analyse", datacenterHighRisk::analyseDatacenterHighRisk);
        runners.put("geoip-city-blacklist", geoIpCityBlacklist::generateScheduled);
        runners.put("geoip-permissive", geoIpPermissive::generateScheduled);
        runners.put("btnbypass-userapps", btnBypass::analyseBtnBypass);
        runners.put("btnbypass-conflict-alert", btnBypassConflictAlert::scan);
        runners.put(BtnAppGeoIpRiskService.MODULE_ID, appGeoIpRisk::scan);
        runners.put(IpTagSubscriptions.MODULE, subscriptions::refresh);
        runners.put(BtnReportVolumeService.HEARTBEAT_SCAN_MODULE, reportVolume::scanHeartbeatIps);
        runners.put("points-dynamic", pointsDynamic::refresh);
        runners.put("swarm-peer-distribution", peerInsights::refreshSwarm);
        runners.put("ban-peer-distribution", peerInsights::refreshBan);
        runners.put(CareerDeduplicationService.MODULE_ID, careerDeduplication::cleanup);
        runners.put(BanSubmissionGuard.MODULE_ID, banSubmissionGuard::cleanup);
        runners.put(AdminMetricsService.CLEANUP_MODULE_ID, adminMetricsService::cleanupHistory);
    }

    public @NotNull Set<String> moduleIds() {
        return Set.copyOf(runners.keySet());
    }

    public @Nullable Runnable runner(String moduleId) {
        return runners.get(moduleId);
    }
}
