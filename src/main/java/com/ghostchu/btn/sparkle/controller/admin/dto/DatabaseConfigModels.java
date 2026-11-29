package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class DatabaseConfigModels {
    private DatabaseConfigModels() {
    }

    public record ConfigEntry(
            @Schema(description = "Key.")
            String key,
            @Schema(description = "Group.")
            String group,
            @Schema(description = "Value.")
            String value,
            @Schema(description = "Value Type.")
            String valueType,
            @Schema(description = "Sensitive.")
            boolean sensitive,
            @Schema(description = "Hot Reload.")
            boolean hotReload,
            @Schema(description = "Environment Override.")
            boolean environmentOverride,
            @Schema(description = "Source.")
            String source,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Updated By.")
            Long updatedBy
    ) {
    }

    public record ConfigSummary(
            @Schema(description = "Total.")
            long total,
            @Schema(description = "Yaml Entries.")
            long yamlEntries,
            @Schema(description = "Database Entries.")
            long databaseEntries,
            @Schema(description = "Sensitive Entries.")
            long sensitiveEntries,
            @Schema(description = "Hot Reload Entries.")
            long hotReloadEntries,
            @Schema(description = "Groups.")
            List<String> groups,
            @Schema(description = "Last Updated At as an ISO 8601 date-time.")
            OffsetDateTime lastUpdatedAt
    ) {
    }

    public record MigrationResult(
            @Schema(description = "Scanned.")
            int scanned,
            @Schema(description = "Inserted.")
            int inserted,
            @Schema(description = "Updated.")
            int updated,
            @Schema(description = "Skipped.")
            int skipped,
            @Schema(description = "Completed At as an ISO 8601 date-time.")
            OffsetDateTime completedAt
    ) {
    }

    public record UpdateConfigRequest(
            @Schema(description = "Key.")
            String key,
            @Schema(description = "Value.")
            String value
    ) {
    }
}
