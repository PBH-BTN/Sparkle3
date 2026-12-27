package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record BtExtensionSettings(
        @Schema(description = "Display the extension chart") boolean visible,
        @Schema(description = "Allow peer collection on registered nodes") boolean enabled,
        @Schema(description = "Download SQLite catalogs and fill missing sizes") boolean catalog,
        @Schema(description = "Fill missing torrent names", defaultValue = "true") Boolean fillName,
        @Schema(description = "Polling interval in minutes", minimum = "1", maximum = "60") int minutes,
        @Schema(description = "Minimum delay between announcements", minimum = "5", maximum = "3600") int seconds,
        @Schema(description = "Public tracker endpoints") List<String> trackers,
        @Schema(description = "Registered BTN-BNSP nodes") List<Node> nodes
) {
    public BtExtensionSettings {
        // Configurations saved before the independent switch always filled missing names.
        if (fillName == null) fillName = true;
    }

    public record Node(@Schema(description = "Node origin") String url,
                       @Schema(description = "Write only. Leave blank to retain the token for an unchanged origin.",
                               accessMode = Schema.AccessMode.WRITE_ONLY) String token) {}
}
