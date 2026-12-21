package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class IpTagModels {
    private IpTagModels() {}

    public record IpTag(@Schema(description = "Public tag name") String name,
                        @Schema(description = "RGB hex color") String color) {}

    public record TagInfo(@Schema(description = "Tag ID") long id,
                          @Schema(description = "Public tag name") String name,
                          @Schema(description = "RGB hex color") String color,
                          @Schema(description = "Edit version") long revision) {}

    public record TagList(@Schema(description = "Tag metadata without members") List<TagInfo> records,
                          @Schema(description = "Number of tags") long total) {}

    public record TagEdit(@Schema(description = "Public tag name, up to 64 characters") String name,
                          @Schema(description = "RGB hex color, e.g. #165DFF") String color,
                          @Schema(description = "IPv4/IPv6 addresses and CIDRs") List<String> networks,
                          @Schema(description = "Required when replacing an existing tag", nullable = true) Long revision) {}

    public record Members(@Schema(description = "Addresses and CIDRs to append") List<String> networks) {}
}
