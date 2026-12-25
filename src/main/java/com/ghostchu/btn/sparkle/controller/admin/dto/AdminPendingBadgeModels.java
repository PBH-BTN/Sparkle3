package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

public final class AdminPendingBadgeModels {
    private AdminPendingBadgeModels() {
    }

    public record PendingBadgesResponse(
            @Schema(description = "Pending item counts keyed by badge identifier (for example, ip-tags:submissions).",
                    additionalPropertiesSchema = Long.class)
            Map<String, Long> badges,
            @Schema(description = "Aggregated pending item counts keyed by admin navigation page ID (for example, ip-tags).",
                    additionalPropertiesSchema = Long.class)
            Map<String, Long> pages
    ) { }
}
