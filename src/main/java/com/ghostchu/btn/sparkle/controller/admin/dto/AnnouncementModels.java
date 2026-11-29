package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AnnouncementModels {
    private AnnouncementModels() {
    }

    public record AnnouncementView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Level.")
            String level,
            @Schema(description = "Placement.")
            String placement,
            @Schema(description = "Title Zh.")
            String titleZh,
            @Schema(description = "Title En.")
            String titleEn,
            @Schema(description = "Content Zh.")
            String contentZh,
            @Schema(description = "Content En.")
            String contentEn,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Dismissible.")
            boolean dismissible,
            @Schema(description = "Sort Order.")
            int sortOrder,
            @Schema(description = "Starts At as an ISO 8601 date-time.")
            OffsetDateTime startsAt,
            @Schema(description = "Ends At as an ISO 8601 date-time.")
            OffsetDateTime endsAt,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Updated By.")
            Long updatedBy
    ) {
    }

    public record PublicAnnouncementView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Level.")
            String level,
            @Schema(description = "Placement.")
            String placement,
            @Schema(description = "Title Zh.")
            String titleZh,
            @Schema(description = "Title En.")
            String titleEn,
            @Schema(description = "Content Zh.")
            String contentZh,
            @Schema(description = "Content En.")
            String contentEn,
            @Schema(description = "Dismissible.")
            boolean dismissible,
            @Schema(description = "Starts At as an ISO 8601 date-time.")
            OffsetDateTime startsAt,
            @Schema(description = "Ends At as an ISO 8601 date-time.")
            OffsetDateTime endsAt,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt
    ) {
    }

    public record AnnouncementInput(
            @Schema(description = "Level.")
            String level,
            @Schema(description = "Placement.")
            String placement,
            @Schema(description = "Title Zh.")
            String titleZh,
            @Schema(description = "Title En.")
            String titleEn,
            @Schema(description = "Content Zh.")
            String contentZh,
            @Schema(description = "Content En.")
            String contentEn,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Dismissible.")
            boolean dismissible,
            @Schema(description = "Sort Order.")
            int sortOrder,
            @Schema(description = "Starts At as an ISO 8601 date-time.")
            OffsetDateTime startsAt,
            @Schema(description = "Ends At as an ISO 8601 date-time.")
            OffsetDateTime endsAt,
            @Schema(description = "Send Inbox.")
            boolean sendInbox
    ) {
    }
}
