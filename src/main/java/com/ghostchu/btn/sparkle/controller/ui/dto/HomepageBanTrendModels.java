package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

public final class HomepageBanTrendModels {
    private HomepageBanTrendModels() {
    }

    public record DailyBanTrends(
            @Schema(description = "UTC date of the ban records in YYYY-MM-DD form.", format = "date")
            String day,
            @Schema(description = "Ban counts grouped by module name for this UTC date.",
                    additionalPropertiesSchema = Long.class)
            Map<String, Long> counts
    ) { }
}
