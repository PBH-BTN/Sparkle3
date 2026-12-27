package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import io.swagger.v3.oas.annotations.media.Schema;

public final class NavigationModels {
    private NavigationModels() {
    }

    public record PublicNavigationItem(
            @Schema(description = "Id.")
            String id,
            @Schema(description = "Label Zh.")
            String labelZh,
            @Schema(description = "Label En.")
            String labelEn,
            @Schema(description = "Href.")
            String href,
            @Schema(description = "Icon.")
            String icon,
            @Schema(description = "Open In New Tab.")
            boolean openInNewTab
    ) {
    }

    public record NavigationItemView(
            @Schema(description = "Id.")
            String id,
            @Schema(description = "Fixed destination, including plugin entries identified by the plugin- prefix.")
            boolean builtIn,
            @Schema(description = "Label Zh.")
            String labelZh,
            @Schema(description = "Label En.")
            String labelEn,
            @Schema(description = "Href.")
            String href,
            @Schema(description = "Icon.")
            String icon,
            @Schema(description = "Sort Order.")
            int sortOrder,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Open In New Tab.")
            boolean openInNewTab,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Updated By.")
            Long updatedBy
    ) {
    }

    public record NavigationItemInput(
            @Schema(description = "Label Zh.")
            String labelZh,
            @Schema(description = "Label En.")
            String labelEn,
            @Schema(description = "Href.")
            String href,
            @Schema(description = "Icon.")
            String icon,
            @Schema(description = "Sort Order.")
            int sortOrder,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Open In New Tab.")
            boolean openInNewTab
    ) {
    }
}
