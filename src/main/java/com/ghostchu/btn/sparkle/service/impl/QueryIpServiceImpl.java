package com.ghostchu.btn.sparkle.service.impl;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.security.SwarmVisibility;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.service.*;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.dto.BanHistoryDto;
import com.ghostchu.btn.sparkle.service.dto.SwarmTrackerDto;
import com.ghostchu.btn.sparkle.service.ipquery.IpScope;
import com.ghostchu.btn.sparkle.util.TimeConverter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Slf4j
@Service
public class QueryIpServiceImpl {
    @Autowired
    private SwarmVisibility visibility;

    @Autowired
    private IBanHistoryService banHistoryService;
    @Autowired
    private ISwarmTrackerService swarmTrackerService;
    @Autowired
    private IpQueryLabelService labelService;
    @Autowired
    private BtnRuntimeConfigService btnConfigService;

    @Autowired
    private TorrentDetailsService torrentDetails;

    public @NotNull IpQueryResult queryForDisplay(String peerIp, Userapp app) {
        var result = queryIp(peerIp, app);
        torrentDetails.populate(result.getBans().getRecords(), BanHistoryDto::getTorrent, BanHistoryDto::setTorrentDetails, app);
        torrentDetails.populate(result.getSwarms().getRecords(), SwarmTrackerDto::getTorrent, SwarmTrackerDto::setTorrentDetails, app);
        return result;
    }

    public @NotNull IpQueryResult queryIp(@NotNull String peerIp, Userapp app) {
        boolean includePrivate = app == null ? visibility.currentViewer() : visibility.applicationViewer(app);
        IpScope scope;
        try {
            scope = IpScope.parse(peerIp);
        } catch (Exception exception) {
            throw new IllegalArgumentException(
                    exception.getMessage() == null
                            ? "Invalid IP address or CIDR"
                            : exception.getMessage(),
                    exception
            );
        }
        peerIp = scope.canonicalCidr();
        String queryIpIncludeModules = btnConfigService.text(
                "queryIpStatistics",
                "includeModules"
        );
        long bansCountingDuration = btnConfigService.longValue(
                "queryIpStatistics",
                "bansCountingDuration"
        );
        long swarmsCountingDuration = btnConfigService.longValue(
                "queryIpStatistics",
                "swarmsCountingDuration"
        );
        long heartbeatDuration = btnConfigService.longValue(
                "queryIpStatistics",
                "heartbeatQueryDuration"
        );
        long trafficMeasureDuration = btnConfigService.longValue(
                "queryIpStatistics",
                "trafficMeasureDuration"
        );
        long torrentsCountingDuration = btnConfigService.longValue(
                "queryIpStatistics",
                "torrentsCountingDuration"
        );
        long syncSwarmInterval = btnConfigService.longValue("syncSwarm", "interval");
        long concurrentDownloadWindow = btnConfigService.reportingWindowMillis("syncSwarm");
        IpQueryResult result = new IpQueryResult();
        result.setColor("#808080");
        var bans = banHistoryService.fetchBanHistory(
                OffsetDateTime.now().minus(bansCountingDuration, ChronoUnit.MILLIS),
                peerIp,
                null,
                List.of(queryIpIncludeModules.split(",")),
                Page.of(1, 1000)
        );
        result.setBans(new IpQueryResult.IpQueryResultBans(bansCountingDuration, bans.getTotal(), bans.getRecords().stream().map(BanHistoryDto::new).toList()));
        var swarms = swarmTrackerService.fetchSwarmTrackersAfter(
                OffsetDateTime.now().minus(swarmsCountingDuration, ChronoUnit.MILLIS),
                peerIp,
                null,
                Page.of(1, 1000), includePrivate
        );
        var concurrency = swarmTrackerService.countPeerConcurrency(
                OffsetDateTime.now().minus(concurrentDownloadWindow, ChronoUnit.MILLIS),
                peerIp, includePrivate
        );
        result.setSwarms(new IpQueryResult.IpQueryResultSwarms(
                syncSwarmInterval,
                swarms.getTotal(),
                swarms.getRecords().stream().map(SwarmTrackerDto::new).toList(),
                concurrency.downloads(),
                concurrency.seeds()
        ));
        long totalToPeerTraffic = 0;
        long totalFromPeerTraffic = 0;
        var trafficMeasureSince = OffsetDateTime.now().minus(trafficMeasureDuration, ChronoUnit.MILLIS);
        var banHistoryTraffic = banHistoryService.sumPeerIpTraffic(trafficMeasureSince, peerIp);
        var swarmTrackerTraffic = swarmTrackerService.sumPeerIpTraffic(trafficMeasureSince, peerIp, includePrivate);
        if (banHistoryTraffic != null) {
            totalToPeerTraffic += banHistoryTraffic.getSumToPeerTraffic();
            totalFromPeerTraffic += banHistoryTraffic.getSumFromPeerTraffic();
        }
        if (swarmTrackerTraffic != null) {
            totalToPeerTraffic += swarmTrackerTraffic.getSumToPeerTraffic();
            totalFromPeerTraffic += swarmTrackerTraffic.getSumFromPeerTraffic();
        }
        totalFromPeerTraffic = Math.max(0, totalFromPeerTraffic);
        totalToPeerTraffic = Math.max(0, totalToPeerTraffic);
        var shareRatio =
                totalFromPeerTraffic == 0 ? 0.0 :
                totalToPeerTraffic == 0 ? 999999999.0 :
                (double) totalFromPeerTraffic / totalToPeerTraffic;
        result.setTraffic(new IpQueryResult.IpQueryTraffic(trafficMeasureDuration, totalToPeerTraffic, totalFromPeerTraffic, shareRatio));
        OffsetDateTime torrentsCountingSince = OffsetDateTime.now().minus(torrentsCountingDuration, ChronoUnit.MILLIS);
        long torrentCount = banHistoryService.countPeerTorrents(torrentsCountingSince, peerIp, includePrivate);
        result.setTorrents(new IpQueryResult.IpQueryTorrents(torrentsCountingDuration, torrentCount));

        var labels = labelService.labels(scope.network(),
                OffsetDateTime.now().minus(heartbeatDuration, ChronoUnit.MILLIS));
        result.setLabelDetails(labels);
        result.setLabels(labels.stream().map(IpQueryLabelService.Label::text).distinct().toList());
        return result;
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class IpQueryResult {
        @JsonProperty("color")
        @Schema(description = "Hexadecimal color used by older clients displaying the result.")
        private String color;
        @JsonProperty("labels")
        @Schema(description = "Display labels retained for older clients.")
        private List<String> labels = Collections.emptyList();
        @JsonProperty("label_details")
        @Schema(description = "Structured labels for matching IP rules and BTN association.")
        private List<IpQueryLabelService.Label> labelDetails = Collections.emptyList();
        @JsonProperty("bans")
        @Schema(description = "Recent ban data, or null when the query has no ban section.",
                types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
        private IpQueryResultBans bans;
        @JsonProperty("swarms")
        @Schema(description = "Recent swarm data, or null when the query has no swarm section.",
                types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
        private IpQueryResultSwarms swarms;
        @JsonProperty("traffic")
        @Schema(description = "Recent traffic, or null when this data is unavailable.",
                types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
        private IpQueryTraffic traffic;
        @JsonProperty("torrents")
        @Schema(description = "Recent torrent activity, or null when this data is unavailable.",
                types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
        private IpQueryTorrents torrents;


        @AllArgsConstructor
        @NoArgsConstructor
        @Data
        public static class IpQueryTorrents {
            @JsonProperty("duration")
            @Schema(description = "Historical query window in milliseconds for banned torrents.")
            private long duration;
            @JsonProperty("count")
            @Schema(description = "Distinct torrents with matching bans in the window.")
            private long count;
        }

        @AllArgsConstructor
        @NoArgsConstructor
        @Data
        public static class IpQueryTraffic {
            @JsonProperty("duration")
            @Schema(description = "Historical measurement window in milliseconds.")
            private long duration;
            @JsonProperty("to_peer_traffic")
            @Schema(description = "Bytes sent to matching peers across ban and swarm observations.")
            private long toPeerTraffic;
            @JsonProperty("from_peer_traffic")
            @Schema(description = "Bytes received from matching peers across ban and swarm observations.")
            private long fromPeerTraffic;
            @JsonProperty("share_ratio")
            @Schema(description = "Received bytes divided by sent bytes. Zero when no bytes were received. 999999999 when bytes were received and none were sent.")
            private double shareRatio;
        }

        @AllArgsConstructor
        @NoArgsConstructor
        @Data
        public static class IpQueryResultBans {
            @JsonProperty("duration") // 提供的是最近 duration 时间内的数据，单位是毫秒
            @Schema(description = "Historical query window in milliseconds for ban observations.")
            private long duration;
            @JsonProperty("total")
            @Schema(description = "Number of matching ban observations before truncation.")
            private long total;
            @JsonProperty("records")
            @Schema(description = "Up to 1,000 matching ban observations.")
            private List<BanHistoryDto> records;
        }

        @AllArgsConstructor
        @NoArgsConstructor
        @Data
        public static class IpQueryResultSwarms {
            @JsonProperty("duration") // 提供的是最近 duration 时间内的数据，单位是毫秒
            @Schema(description = "Configured swarm reporting interval in milliseconds.")
            private long duration;
            @JsonProperty("total")
            @Schema(description = "Number of matching swarm observations in the historical query window.")
            private long total;
            @JsonProperty("records")
            @Schema(description = "Up to 1,000 matching swarm observations.")
            private List<SwarmTrackerDto> records;
            @JsonProperty("concurrent_download_torrents_count")
            @Schema(description = "Distinct torrents the peers were downloading in the recent swarm reporting window.")
            private long concurrentDownloadTorrentsCount;
            @JsonProperty("concurrent_seeding_torrents_count")
            @Schema(description = "Distinct torrents the peers were seeding in the recent swarm reporting window.")
            private long concurrentSeedingTorrentsCount;
        }
    }

}
