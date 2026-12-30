package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class HomepageStatisticsModels {
    private HomepageStatisticsModels() {
    }

    public record ModuleConfig(
            @Schema(description = "Module.")
            String module,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Spring 6-field cron expression, or '-' to disable scheduled refreshes.")
            String schedule
    ) {
    }

    public record ModuleStatus(
            @Schema(description = "Module.")
            String module,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Spring 6-field cron expression, or '-' to disable scheduled refreshes.")
            String schedule,
            @Schema(description = "Running.")
            boolean running,
            @Schema(description = "Last Started At as an ISO 8601 date-time.")
            OffsetDateTime lastStartedAt,
            @Schema(description = "Last Finished At as an ISO 8601 date-time.")
            OffsetDateTime lastFinishedAt,
            @Schema(description = "Next Refresh At as an ISO 8601 date-time.")
            OffsetDateTime nextRefreshAt,
            @Schema(description = "Last Duration Ms.")
            long lastDurationMs,
            @Schema(description = "Trigger.")
            String trigger,
            @Schema(description = "Triggered By.")
            Long triggeredBy,
            @Schema(description = "Last Error.")
            String lastError
    ) {
    }

    public record AdminResponse(
            @Schema(description = "Modules.")
            List<ModuleStatus> modules,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }

    public record ConfigUpdate(
            @Schema(description = "One or more module updates. Use the module identifiers returned by GET /api/admin/homepage-statistics.", requiredMode = Schema.RequiredMode.REQUIRED)
            List<ModuleConfig> modules
    ) {
    }

    public record RefreshRequest(
            @Schema(description = "A module identifier from GET /api/admin/homepage-statistics. Omit or use all to request a full refresh.")
            String module
    ) {
    }
}
