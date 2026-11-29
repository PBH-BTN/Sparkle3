package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public final class RulePreviewModels {
    private RulePreviewModels() {
    }

    public record RulePreviewEntry(
            @Schema(description = "Source.")
            String source,
            @Schema(description = "Category.")
            String category,
            @Schema(description = "Content.")
            String content
    ) {
    }

    public record RulePreviewSection(
            @Schema(description = "Type.")
            String type,
            @Schema(description = "Entries.")
            List<RulePreviewEntry> entries
    ) {
    }

    public record RulePreviewResponse(
            @Schema(description = "Sections.")
            List<RulePreviewSection> sections,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }
}
