package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jetbrains.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.List;

public final class PluginAdminModels {
    private PluginAdminModels() {
    }

    public record PluginMenuItemView(
            @Schema(description = "Unique menu item identifier within the plugin") String id,
            @Schema(description = "Chinese menu label") String labelZh,
            @Schema(description = "English menu label") String labelEn,
            @Schema(description = "Optional Arco Design icon identifier", nullable = true) @Nullable String icon,
            @Schema(description = "Display sort order") int order
    ) {
    }

    public record PluginSummaryView(
            @Schema(description = "Unique plugin identifier") String id,
            @Schema(description = "Human-readable plugin name") String name,
            @Schema(description = "Plugin version string") String version,
            @Schema(description = "Short plugin description", nullable = true) @Nullable String description,
            @Schema(description = "Plugin author", nullable = true) @Nullable String author,
            @Schema(description = "Current lifecycle state: LOADED, ENABLED, FAILED, or DISABLED") String state,
            @Schema(description = "Error summary when plugin failed to load", nullable = true) @Nullable String errorMessage,
            @Schema(description = "Timestamp when the plugin JAR was loaded", nullable = true) @Nullable OffsetDateTime loadedAt,
            @Schema(description = "Whether the plugin ships embedded admin UI assets") boolean hasUi,
            @Schema(description = "Whether the plugin registered an admin HTTP API handler") boolean hasHttpApi,
            @Schema(description = "Plugin sub-menu items shown under the Admin Plugins tab") List<PluginMenuItemView> menus
    ) {
    }

    public record PluginListResponse(
            @Schema(description = "Whether the Sparkle3 plugin loader is enabled") boolean enabled,
            @Schema(description = "Configured plugin directory path") String directory,
            @Schema(description = "Discovered plugins sorted by plugin ID") List<PluginSummaryView> plugins
    ) {
    }
}
