package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

public final class CommunityGroupPublicModels {
    private CommunityGroupPublicModels() {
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
            @Schema(description = "Teams.")
            List<TeamView> teams,
            @Schema(description = "Github Linked.")
            boolean githubLinked,
            @Schema(description = "Github Login.")
            String githubLogin,
            @Schema(description = "Github Configured.")
            boolean githubConfigured
    ) {
    }

    public record TeamView(
            @Schema(description = "Slug.")
            String slug,
            @Schema(description = "Name.")
            String name
    ) {
    }

    public record TeamStatusView(
            @Schema(description = "Slug.")
            String slug,
            @Schema(description = "Name.")
            String name,
            @Schema(description = "State.")
            String state
    ) {
    }

    public record GithubStatusView(
            @Schema(description = "Group Id.")
            long groupId,
            @Schema(description = "Status.")
            String status,
            @Schema(description = "Organization State.")
            String organizationState,
            @Schema(description = "Teams.")
            List<TeamStatusView> teams,
            @Schema(description = "Message.")
            String message,
            @Schema(description = "Checked At as an ISO 8601 date-time.")
            OffsetDateTime checkedAt
    ) {
    }

    public record GithubJoinResult(
            @Schema(description = "Status.")
            String status,
            @Schema(description = "Message.")
            String message
    ) {
    }
}
