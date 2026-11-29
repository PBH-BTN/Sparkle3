package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

public final class TrafficStatisticsModels {
    private static final String DECIMAL = "^[0-9]+(?:\\.[0-9]+)?$";

    public record NetworkTrafficAccess(boolean reported, boolean confirmed, boolean activity,
                                       boolean averageLoss, boolean totalLoss) {
        public boolean traffic() {
            return reported || confirmed || activity || averageLoss;
        }
    }
    private TrafficStatisticsModels() { }
    public record TrafficPage(
            @Schema(description = "Daily traffic rows on this page.") java.util.List<DailyTraffic> records,
            @Schema(description = "One-based page number.") long current,
            @Schema(description = "Maximum number of daily rows per page.") int size,
            @Schema(description = "Total number of matching daily rows.") long total,
            @Schema(description = "Total number of available pages.") long pages
    ) { }
    public record DailyTraffic(
            @Schema(description = "UTC calendar day for the aggregate.", format = "date") String day,
            @Schema(description = "Daily metrics encoded as decimal strings. Network-wide responses omit metric "
                    + "groups hidden from the caller by instance settings.", implementation = TrafficMetrics.class)
            Map<String, String> metrics
    ) { }

    @Schema(additionalPropertiesSchema = TrafficMetricValue.class)
    private record TrafficMetrics(
            @Schema(description = "Upload bytes reported by participating applications.", pattern = DECIMAL, example = "0") String upload,
            @Schema(description = "Download bytes reported by participating applications.", pattern = DECIMAL, example = "0") String download,
            @Schema(description = "Confirmed upload bytes.", pattern = DECIMAL, example = "0") String uploadAck,
            @Schema(description = "Confirmed download bytes.", pattern = DECIMAL, example = "0") String downloadAck,
            @Schema(description = "Accumulated seeding activity in seconds.", pattern = DECIMAL, example = "0") String seeding,
            @Schema(description = "Accumulated downloading activity in seconds.", pattern = DECIMAL, example = "0") String downloading,
            @Schema(description = "Bytes uploaded before bans in a personal daily record.", pattern = DECIMAL, example = "0") String loss,
            @Schema(description = "Trimmed average per-user loss in bytes in a network-wide daily record.", pattern = DECIMAL, example = "0") String averageLoss,
            @Schema(description = "Total network-wide loss in bytes on this day.", pattern = DECIMAL, example = "0") String totalLoss,
            @Schema(description = "Loss as a percentage of reported upload. Network-wide records report a trimmed average of user percentages.",
                    pattern = DECIMAL, example = "0") String lossRatio
    ) { }

    @Schema(type = "string", pattern = DECIMAL, example = "0")
    private static final class TrafficMetricValue { }
}
