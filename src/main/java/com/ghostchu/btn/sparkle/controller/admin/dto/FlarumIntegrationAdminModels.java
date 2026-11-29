package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import io.swagger.v3.oas.annotations.media.Schema;

public final class FlarumIntegrationAdminModels {
    private FlarumIntegrationAdminModels() {
    }

    public record SettingsView(
            @Schema(description = "Token Configured.")
            boolean tokenConfigured,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Updated By.")
            Long updatedBy
    ) {
    }

    public record UpdateTokenRequest(
            @Schema(description = "Replacement shared credential, at least 16 characters after trimming.")
            String token,
            @Schema(description = "True clears the credential and takes precedence over token.")
            Boolean clearToken
    ) {
    }
}
