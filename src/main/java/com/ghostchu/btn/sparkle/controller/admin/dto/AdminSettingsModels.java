package com.ghostchu.btn.sparkle.controller.admin.dto;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AdminSettingsModels {
    private AdminSettingsModels() {
    }

    public record StatisticsSettings(
            @Schema(description = "Whether traffic ranking statistics are enabled.")
            boolean enabled,
            @Schema(description = "Aggregation window, from 1 to 90 UTC calendar days.", requiredMode = Schema.RequiredMode.REQUIRED)
            int windowDays
        ) {
    }

    public record StatisticsCacheClearResult(
            @Schema(description = "Whether the traffic ranking Redis cache was invalidated.")
            boolean cleared
        ) {
    }

    public record HomepageDisplaySettings(@Schema(description = "Whether the homepage network traffic display is enabled.")
                                          boolean enabled, @Schema(description = "Restrict reported transfer totals to staff.")
                                                           boolean reportedStaffOnly,
                                          @Schema(description = "Restrict confirmed transfer totals to staff.")
                                          boolean confirmedStaffOnly, @Schema(description = "Restrict traffic activity metrics to staff.")
                                                                      boolean activityStaffOnly,
                                          @Schema(description = "Restrict average loss metrics to staff.")
                                          boolean averageLossStaffOnly, @Schema(description = "Restrict total loss metrics to staff.")
                                                                        boolean totalLossStaffOnly) {
    }

    public record ContactTemplateSettings(
            @Schema(description = "Non-blank subject template containing {{title}}, up to 255 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String subject,
            @Schema(description = "Non-blank body template containing {{content}}, up to 20000 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String body
        ) {
    }

    public record SiteFeatureSettings(
            @Schema(description = "Client Discovery Enabled.")
            boolean clientDiscoveryEnabled
        ) {
    }
}
