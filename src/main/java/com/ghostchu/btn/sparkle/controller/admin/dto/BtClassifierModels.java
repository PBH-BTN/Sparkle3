package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class BtClassifierModels {
    public record Classifier(
            @Schema(description = "Reclassify eligible torrents on import") boolean enabled,
            @Schema(description = "Unique administrator-defined labels") List<String> tags,
            @Schema(description = "Rules in execution order") List<Rule> rules) {}

    public record Rule(
            @Schema(description = "Evaluate this rule") boolean enabled,
            @Schema(description = "Match at least one name fragment") List<String> any,
            @Schema(description = "Require every name fragment") List<String> all,
            @Schema(description = "Reject names containing any excluded fragment") List<String> exclude,
            @Schema(description = "Allowed filename suffixes without leading dots") List<String> extensions,
            @Schema(description = "Inclusive minimum size in MiB") Integer minMiB,
            @Schema(description = "Inclusive maximum size in MiB") Integer maxMiB,
            @Schema(description = "Labels assigned on match") List<String> tags,
            @Schema(description = "Stop after this rule matches") boolean stop) {}

    public record Preview(
            @Schema(description = "Unsaved classifier to test") Classifier classifier,
            @Schema(description = "Example torrent name") String name,
            @Schema(description = "Example size in MiB") int sizeMiB) {}
}
