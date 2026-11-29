package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class TaskStatusModels {
    private TaskStatusModels() {
    }

    public record TaskRunView(
            @Schema(description = "Trigger.")
            String trigger,
            @Schema(description = "Result.")
            String result,
            @Schema(description = "Started At as an ISO 8601 date-time.")
            OffsetDateTime startedAt,
            @Schema(description = "Finished At as an ISO 8601 date-time.")
            OffsetDateTime finishedAt,
            @Schema(description = "Duration Ms.")
            long durationMs,
            @Schema(description = "Message.")
            String message
    ) {
    }

    public record TaskStatusView(
            @Schema(description = "Id.")
            String id,
            @Schema(description = "Group.")
            String group,
            @Schema(description = "Kind.")
            String kind,
            @Schema(description = "Schedule Type.")
            String scheduleType,
            @Schema(description = "Module Id.")
            String moduleId,
            @Schema(description = "Module Enabled.")
            Boolean moduleEnabled,
            @Schema(description = "Manual Executable.")
            boolean manualExecutable,
            @Schema(description = "Name Key.")
            String nameKey,
            @Schema(description = "Description Key.")
            String descriptionKey,
            @Schema(description = "Schedule.")
            String schedule,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Running Count.")
            int runningCount,
            @Schema(description = "Next Run At as an ISO 8601 date-time.")
            OffsetDateTime nextRunAt,
            @Schema(description = "Last Started At as an ISO 8601 date-time.")
            OffsetDateTime lastStartedAt,
            @Schema(description = "Last Finished At as an ISO 8601 date-time.")
            OffsetDateTime lastFinishedAt,
            @Schema(description = "Current Duration Ms.")
            long currentDurationMs,
            @Schema(description = "Last Duration Ms.")
            long lastDurationMs,
            @Schema(description = "Last Trigger.")
            String lastTrigger,
            @Schema(description = "Last Result.")
            String lastResult,
            @Schema(description = "Last Message.")
            String lastMessage,
            @Schema(description = "Last Error.")
            String lastError,
            @Schema(description = "Schedule Error.")
            String scheduleError,
            @Schema(description = "Recent Runs.")
            List<TaskRunView> recentRuns
    ) {
    }

    public record TaskStatusResponse(
            @Schema(description = "Tasks.")
            List<TaskStatusView> tasks,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }

    public record TaskTriggerResponse(
            @Schema(description = "Task Id.")
            String taskId,
            @Schema(description = "Started.")
            boolean started
    ) {
    }
}
