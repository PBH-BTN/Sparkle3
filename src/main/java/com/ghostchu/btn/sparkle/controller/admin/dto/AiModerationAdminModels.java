package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AiModerationAdminModels {
    private AiModerationAdminModels() {
    }

    public record AiModerationSettingsView(
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Base Url.")
            String baseUrl,
            @Schema(description = "Api Key Configured.")
            boolean apiKeyConfigured,
            @Schema(description = "Model.")
            String model,
            @Schema(description = "Rubric.")
            String rubric,
            @Schema(description = "Timeout Seconds.")
            int timeoutSeconds,
            @Schema(description = "Max Attempts.")
            int maxAttempts,
            @Schema(description = "Moderate Avatars.")
            boolean moderateAvatars
    ) {
    }

    public record IpQueryCommentSettingsView(
            @Schema(description = "Comments Enabled.")
            boolean commentsEnabled,
            @Schema(description = "Comments Visible.")
            boolean commentsVisible,
            @Schema(description = "Max Length.")
            int maxLength,
            @Schema(description = "Hourly Limit.")
            int hourlyLimit
    ) {
    }

    public record ModerationMetricsView(
            @Schema(description = "Pending.")
            long pending,
            @Schema(description = "Running.")
            long running,
            @Schema(description = "Approved.")
            long approved,
            @Schema(description = "Rejected.")
            long rejected,
            @Schema(description = "Failed.")
            long failed
    ) {
    }

    public record ModerationJobView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Content Type.")
            String contentType,
            @Schema(description = "Content Ref Id.")
            long contentRefId,
            @Schema(description = "Content Version.")
            long contentVersion,
            @Schema(description = "Subject User Id.")
            Long subjectUserId,
            @Schema(description = "Status.")
            String status,
            @Schema(description = "Attempt Count.")
            int attemptCount,
            @Schema(description = "Max Attempts.")
            int maxAttempts,
            @Schema(description = "Provider Model.")
            String providerModel,
            @Schema(description = "Rejection Reason.")
            String rejectionReason,
            @Schema(description = "Last Error.")
            String lastError,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "Completed At as an ISO 8601 date-time.")
            OffsetDateTime completedAt
    ) {
    }

    public record ModerationQueueView(
            @Schema(description = "Moderation queue metrics.")
            ModerationMetricsView metrics,
            @Schema(description = "Most recent moderation jobs.")
            List<ModerationJobView> recentJobs,
            @Schema(description = "When the queue was read.")
            OffsetDateTime generatedAt
    ) {
    }

    public record AiModerationAdminView(
            @Schema(description = "Settings.")
            AiModerationSettingsView settings,
            @Schema(description = "Comments.")
            IpQueryCommentSettingsView comments,
            @Schema(description = "Metrics.")
            ModerationMetricsView metrics,
            @Schema(description = "Recent Jobs.")
            List<ModerationJobView> recentJobs,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }

    public record AiModerationSettingsUpdate(
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Base Url.")
            String baseUrl,
            @Schema(description = "Api Key.")
            String apiKey,
            @Schema(description = "Clear Api Key.")
            boolean clearApiKey,
            @Schema(description = "Model.")
            String model,
            @Schema(description = "Rubric.")
            String rubric,
            @Schema(description = "Timeout Seconds.")
            int timeoutSeconds,
            @Schema(description = "Max Attempts.")
            int maxAttempts,
            @Schema(description = "Moderate Avatars.")
            boolean moderateAvatars
    ) {
    }

    public record IpQueryCommentSettingsUpdate(
            @Schema(description = "Comments Enabled.")
            boolean commentsEnabled,
            @Schema(description = "Comments Visible.")
            boolean commentsVisible,
            @Schema(description = "Max Length.")
            int maxLength,
            @Schema(description = "Hourly Limit.")
            int hourlyLimit
    ) {
    }

    public record ModerationTestRequest(
            @Schema(description = "Content.")
            String content
        ) {
    }

    public record ModerationTestResult(
            @Schema(description = "Approved.")
            boolean approved,
            @Schema(description = "Reason.")
            String reason,
            @Schema(description = "Categories.")
            List<String> categories,
            @Schema(description = "Confidence.")
            double confidence
    ) {
    }

    public record RequeueResult(
            @Schema(description = "Jobs Created.")
            int jobsCreated
        ) {
    }
}
