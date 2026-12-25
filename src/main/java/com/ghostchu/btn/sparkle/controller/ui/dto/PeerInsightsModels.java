package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public final class PeerInsightsModels {
    private PeerInsightsModels() {
    }

    public record PeerVersionCount(
            @Schema(description = "Name.")
            String name,
            @Schema(description = "Peers.")
            long peers
    ) {
    }

    public record PeerTorrentSeries(
            @Schema(description = "Torrent Id.")
            String torrentId,
            @Schema(description = "Values.")
            List<Long> values
    ) {
    }

    public record SwarmPeerInsightsResponse(
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Days.")
            int days,
            @Schema(description = "Ip Versions.")
            List<PeerVersionCount> ipVersions,
            @Schema(description = "Categories.")
            List<String> categories,
            @Schema(description = "Per-torrent peer count series covering up to the top 50 hot torrents in each time bucket.")
            List<PeerTorrentSeries> series,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }

    public record BanPeerInsightsResponse(
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Days.")
            int days,
            @Schema(description = "Ip Versions.")
            List<PeerVersionCount> ipVersions,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }
}
