package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class GithubSyncModels {
    private GithubSyncModels() {
    }

    public record SourceView(
            @Schema(description = "Id.")
            String id,
            @Schema(description = "Kind.")
            String kind,
            @Schema(description = "Default File Name.")
            String defaultFileName,
            @Schema(description = "Available.")
            boolean available,
            @Schema(description = "Optional display label for dynamic sources such as IP tags.", nullable = true)
            String label
    ) {
    }

    public record TargetView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Name.")
            String name,
            @Schema(description = "Repository Owner.")
            String repositoryOwner,
            @Schema(description = "Repository Name.")
            String repositoryName,
            @Schema(description = "Branch Name.")
            String branchName,
            @Schema(description = "File Path.")
            String filePath,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Source Ids.")
            List<String> sourceIds,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Last Attempt At as an ISO 8601 date-time.")
            OffsetDateTime lastAttemptAt,
            @Schema(description = "Last Success At as an ISO 8601 date-time.")
            OffsetDateTime lastSuccessAt,
            @Schema(description = "Last Error.")
            String lastError,
            @Schema(description = "Last Commit Sha.")
            String lastCommitSha
    ) {
    }

    public record TargetInput(
            @Schema(description = "Display name of this synchronization target, up to 128 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String name,
            @Schema(description = "GitHub repository owner or organization, up to 100 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String repositoryOwner,
            @Schema(description = "GitHub repository name, up to 100 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String repositoryName,
            @Schema(description = "Destination branch, up to 255 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String branchName,
            @Schema(description = "Repository-relative destination file path, up to 1024 characters, without whitespace, a leading or trailing slash, or two consecutive dots.", requiredMode = Schema.RequiredMode.REQUIRED)
            String filePath,
            @Schema(description = "Whether this target participates in synchronization.")
            boolean enabled,
            @Schema(description = "One or more available rule source identifiers from the GitHub synchronization settings.", requiredMode = Schema.RequiredMode.REQUIRED)
            List<String> sourceIds
    ) {
    }

    public record SettingsView(
            @Schema(description = "Schedule.")
            String schedule,
            @Schema(description = "Token Configured.")
            boolean tokenConfigured,
            @Schema(description = "Sources.")
            List<SourceView> sources,
            @Schema(description = "Targets.")
            List<TargetView> targets
    ) {
    }

    public record UpdateSettingsRequest(
            @Schema(description = "Six-field Spring cron expression. A single hyphen disables scheduled GitHub synchronization.", requiredMode = Schema.RequiredMode.REQUIRED)
            String schedule,
            @Schema(description = "Optional replacement GitHub credential. Blank preserves the saved credential unless clearToken is true.")
            String personalAccessToken,
            @Schema(description = "True clears the saved GitHub credential.")
            Boolean clearToken
    ) {
    }

    public record TargetRunResult(
            @Schema(description = "Target Id.")
            long targetId,
            @Schema(description = "Target Name.")
            String targetName,
            @Schema(description = "Success.")
            boolean success,
            @Schema(description = "Message.")
            String message,
            @Schema(description = "Commit Sha.")
            String commitSha
    ) {
    }

    public record RunResult(
            @Schema(description = "Total.")
            int total,
            @Schema(description = "Succeeded.")
            int succeeded,
            @Schema(description = "Failed.")
            int failed,
            @Schema(description = "Results.")
            List<TargetRunResult> results
    ) {
    }
}
