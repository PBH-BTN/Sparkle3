package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public final class FeatureModels {
    private FeatureModels() {
    }

    public record FeatureAvailabilityView(
            @Schema(description = "Afdian Configured.")
            boolean afdianConfigured,
            @Schema(description = "Community Groups Available.")
            boolean communityGroupsAvailable,
            @Schema(description = "Member Platforms Configured.")
            boolean memberPlatformsConfigured
    ) {
    }
}
