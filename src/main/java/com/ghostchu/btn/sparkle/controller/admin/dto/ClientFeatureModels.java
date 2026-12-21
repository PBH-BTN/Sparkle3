package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class ClientFeatureModels {
    private ClientFeatureModels() {}

    public record Rule(
            @Schema(description = "Peer ID format or literal match", allowableValues = {"AZ", "SHADOW", "MAINLINE", "SIMPLE", "SPECIAL", "PREFIX", "NAME"}) String mode,
            @Schema(description = "Format code, Peer ID literal or reported name fragment") String feature,
            @Schema(description = "Displayed client type") String client,
            @Schema(description = "Required stored Peer ID prefix, empty to ignore") String requiredPeer,
            @Schema(description = "Required case-insensitive reported name fragment, empty to ignore") String requiredName,
            @Schema(description = "Group number within this client type") int group,
            @Schema(description = "Require all features in this group instead of any one") boolean matchAll,
            @Schema(description = "Client priority from -9999 to 9999. When several rules match, the highest priority wins; ties keep the built-in matching order") int priority
    ) {}

    public record Rules(
            @Schema(description = "Current revision, required for optimistic updates") int revision,
            @Schema(description = "Recognition rules sharing requirements per client type") List<Rule> rules
    ) {}
}
