package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public final class HomeStatisticsModels {
    private HomeStatisticsModels() {
    }

    public record ChartDatum(
            @Schema(description = "Name.")
            String name,
            @Schema(description = "Value.")
            long value
    ) {
    }

    public record ChartSeries(
            @Schema(description = "Name.")
            String name,
            @Schema(description = "Values.")
            List<Long> values
    ) {
    }

    public record DistributionChart(
            @Schema(description = "Data.")
            List<ChartDatum> data
    ) {
    }

    public record StackedAreaChart(
            @Schema(description = "Categories.")
            List<String> categories,
            @Schema(description = "Series.")
            List<ChartSeries> series
    ) {
    }

    public record HomeNetworkStatisticsResponse(
            @Schema(description = "Days.")
            int days,
            @Schema(description = "Source.")
            String source,
            @Schema(description = "Peer Ids.")
            DistributionChart peerIds,
            @Schema(description = "Client Names.")
            DistributionChart clientNames,
            @Schema(description = "Client Name Trend.")
            StackedAreaChart clientNameTrend,
            @Schema(description = "Geo Cities.")
            StackedAreaChart geoCities,
            @Schema(description = "Ip Versions.")
            StackedAreaChart ipVersions,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }

    public record HomeCompanionStatisticsResponse(
            @Schema(description = "Companion Versions.")
            DistributionChart companionVersions,
            @Schema(description = "Companion Ip Versions.")
            DistributionChart companionIpVersions,
            @Schema(description = "Companion Geo Ip.")
            DistributionChart companionGeoIp,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }
}
