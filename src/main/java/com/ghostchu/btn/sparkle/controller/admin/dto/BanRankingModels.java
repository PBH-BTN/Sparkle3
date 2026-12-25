package com.ghostchu.btn.sparkle.controller.admin.dto;

import com.ghostchu.btn.sparkle.controller.ui.dto.GeoIpFilter;
import com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

public final class BanRankingModels {
    private BanRankingModels() {}

    public record Filters(
            @Schema(description = "Exact torrent ID, also accepts decimal strings") Long torrentId,
            @Schema(description = "Peer IP or CIDR") String peerIp,
            @Schema(description = "Peer port") Integer peerPort,
            @Schema(description = "Peer ID") String peerId,
            @Schema(description = "Peer ID comparison") TextMatchMode peerIdMatchMode,
            @Schema(description = "Client name") String peerClientName,
            @Schema(description = "Client comparison") TextMatchMode peerClientNameMatchMode,
            @Schema(description = "Exact module names, omitted for ProgressCheatBlocker and MultiDialingBlocker, [] for all") List<String> modules,
            @Schema(description = "Rule substring") String rule,
            @Schema(description = "Description substring") String description,
            @Schema(description = "Stored GeoIP conditions") GeoIpFilter geoIp) {}

    public record Query(@Schema(description = "Conditions for a new search") Filters filters,
                        @Schema(description = "Recompute the last 24 hours") Boolean refresh,
                        @Schema(description = "Reuse this snapshot when paging") UUID snapshot,
                        @Schema(description = "One-based page") Integer page,
                        @Schema(description = "Page size, 1–100") Integer size) {}

    public record Row(@Schema(description = "Aggregated IPv4 or IPv6 CIDR network") String network,
                      @Schema(description = "IP family") int version,
                      @Schema(description = "Matching records") long bans,
                      @Schema(description = "Representative GeoIP without host address") IPGeoData peerGeoip) {}

    public record Snapshot(@Schema(description = "Immutable ranking ID") UUID id,
                           @Schema(description = "Inclusive UTC start") String start,
                           @Schema(description = "Exclusive UTC end") String end,
                           @Schema(description = "Matching bans") long bans,
                           @Schema(description = "IPv4 networks") int ipv4,
                           @Schema(description = "IPv6 networks") int ipv6,
                           @Schema(description = "IPv4 aggregation prefix length") int ipv4Prefix,
                           @Schema(description = "IPv6 aggregation prefix length") int ipv6Prefix) {
        public Snapshot {
            if (ipv4Prefix == 0) ipv4Prefix = 24;
            if (ipv6Prefix == 0) ipv6Prefix = 56;
        }
    }

    public record Page(@Schema(description = "Window and totals") Snapshot snapshot,
                       @Schema(description = "Served from cache") boolean cached,
                       @Schema(description = "First 100 networks per family in global order") List<Row> leaders,
                       @Schema(description = "Current page") List<Row> records,
                       @Schema(description = "Live tags covering entire ranked networks") java.util.Map<String, List<IpTagModels.IpTag>> ipTags,
                       @Schema(description = "Page number") int current,
                       @Schema(description = "Page size") int size,
                       @Schema(description = "Network count") int total,
                       @Schema(description = "Page count") int pages) {}
}
