package com.ghostchu.btn.sparkle.controller.admin.dto;
import io.swagger.v3.oas.annotations.media.Schema;

public final class ContentModerationAdminModels {
    private ContentModerationAdminModels() {}

    public record DictionaryUpdate(
            @Schema(description = "Current dictionary version as a decimal string from the settings response.")
            String version,
            @Schema(description = "Enabled.")
            Boolean enabled,
            @Schema(description = "Words.")
            String words
        ) {}
}
