package com.ghostchu.btn.sparkle.service.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record SwarmStatisticsStatusDto(
        @Schema(description = "Enabled.")
        boolean enabled,
        @Schema(description = "Running.")
        boolean running,
        @Schema(description = "Refresh Interval Minutes.")
        int refreshIntervalMinutes,
        @Schema(description = "Window Days.")
        int windowDays,
        @Schema(description = "Last Started At as an ISO 8601 date-time.")
        OffsetDateTime lastStartedAt,
        @Schema(description = "Last Finished At as an ISO 8601 date-time.")
        OffsetDateTime lastFinishedAt,
        @Schema(description = "Last Duration Ms.")
        long lastDurationMs,
        @Schema(description = "Updated Users.")
        int updatedUsers,
        @Schema(description = "Trigger.")
        String trigger,
        @Schema(description = "Triggered By.")
        Long triggeredBy,
        @Schema(description = "Data Updated At as an ISO 8601 date-time.")
        OffsetDateTime dataUpdatedAt,
        @Schema(description = "Stale.")
        boolean stale,
        @Schema(description = "Last Error.")
        String lastError
) {
}
