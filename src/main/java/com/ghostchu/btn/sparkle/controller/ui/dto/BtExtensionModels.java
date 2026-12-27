package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class BtExtensionModels {
    public record Point(@Schema(description = "UTC epoch hour") long bucket,
                        @Schema(description = "BEP 10 extension name") String name,
                        @Schema(description = "Observation count") long total) {}

    public record Trend(@Schema(description = "Display on the homepage") boolean visible,
                        @Schema(description = "Last UTC epoch hour") long end,
                        @Schema(description = "Nonzero observations for the top 20 extensions") List<Point> points) {}
}
