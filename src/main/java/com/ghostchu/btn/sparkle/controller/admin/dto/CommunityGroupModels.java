package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class CommunityGroupModels {
    private CommunityGroupModels() {
    }

    public record GithubTeamInput(
            @Schema(description = "Slug.")
            String slug,
            @Schema(description = "Name.")
            String name
    ) {
    }

    public record GithubTeamView(
            @Schema(description = "Slug.")
            String slug,
            @Schema(description = "Name.")
            String name
    ) {
    }

    public record GroupInput(
            @Schema(description = "Unique slug of up to 128 letters, digits, dots, underscores or hyphens, stored in lowercase.", requiredMode = Schema.RequiredMode.REQUIRED)
            String slug,
            @Schema(description = "GITHUB for organization teams, or LINK for an external destination.", requiredMode = Schema.RequiredMode.REQUIRED)
            String type,
            @Schema(description = "Chinese group title, up to 255 characters. Supply at least one localized title.")
            String titleZh,
            @Schema(description = "English group title, up to 255 characters. Supply at least one localized title.")
            String titleEn,
            @Schema(description = "Chinese description, up to 5000 characters.")
            String descriptionZh,
            @Schema(description = "English description, up to 5000 characters.")
            String descriptionEn,
            @Schema(description = "Group destination. Required for LINK groups.")
            String url,
            @Schema(description = "GitHub organization slug, required for GITHUB groups.")
            String githubOrganization,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Display ordering from -10000 to 10000.")
            int sortOrder,
            @Schema(description = "Team slugs and display names. At least one team is required for a GITHUB group.")
            List<GithubTeamInput> teams
    ) {
    }

    public record GroupView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Slug.")
            String slug,
            @Schema(description = "Type.")
            String type,
            @Schema(description = "Title Zh.")
            String titleZh,
            @Schema(description = "Title En.")
            String titleEn,
            @Schema(description = "Description Zh.")
            String descriptionZh,
            @Schema(description = "Description En.")
            String descriptionEn,
            @Schema(description = "Url.")
            String url,
            @Schema(description = "Github Organization.")
            String githubOrganization,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Sort Order.")
            int sortOrder,
            @Schema(description = "Teams.")
            List<GithubTeamView> teams,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Updated By.")
            Long updatedBy
    ) {
    }

    public record SettingsUpdateRequest(
            @Schema(description = "Optional replacement GitHub token of up to 4096 characters. A blank value preserves the credential unless clearToken is true.")
            String personalAccessToken,
            @Schema(description = "True clears the GitHub community credential.")
            Boolean clearToken,
            @Schema(description = "HTTP or HTTPS base URL for the GitHub community integration, with no query or fragment.", requiredMode = Schema.RequiredMode.REQUIRED)
            String apiBaseUrl
    ) {
    }

    public record SettingsView(
            @Schema(description = "Token Configured.")
            boolean tokenConfigured,
            @Schema(description = "Api Base Url.")
            String apiBaseUrl,
            @Schema(description = "Groups.")
            List<GroupView> groups
    ) {
    }

    public record TeamValidationRequest(
            @Schema(description = "GitHub organization containing the requested teams.", requiredMode = Schema.RequiredMode.REQUIRED)
            String organization,
            @Schema(description = "One or more team slugs to look up in this organization.", requiredMode = Schema.RequiredMode.REQUIRED)
            List<String> teamSlugs
    ) {
    }

    public record TeamValidationView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Slug.")
            String slug,
            @Schema(description = "Name.")
            String name
    ) {
    }

    public record TeamValidationResult(
            @Schema(description = "Organization.")
            String organization,
            @Schema(description = "Teams.")
            List<TeamValidationView> teams
    ) {
    }
}
