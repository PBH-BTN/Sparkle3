package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

public final class TrafficStatisticsModels {
    public record NetworkTrafficAccess(boolean reported, boolean confirmed, boolean activity,
                                       boolean averageLoss, boolean totalLoss) {
        public boolean traffic() {
            return reported || confirmed || activity || averageLoss;
        }
    }
    private TrafficStatisticsModels() { }
    public record TrafficPage(java.util.List<DailyTraffic> records, long current, int size, long total, long pages) { }
    public record DailyTraffic(
            @Schema(description = "UTC calendar day for the aggregate.", format = "date") String day,
            @Schema(description = """
                    Metric names map to decimal strings. upload and download are reported bytes. uploadAck and
                    downloadAck are confirmed bytes. seeding and downloading are accumulated seconds. loss,
                    averageLoss and totalLoss are traffic-loss values in bytes. lossRatio is a percentage.
                    The network response omits metric groups hidden from the caller by instance settings.
                    """)
            Map<String, String> metrics
    ) { }
}
