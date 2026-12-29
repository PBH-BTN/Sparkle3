package com.ghostchu.btn.sparkle.service.signature;

import io.swagger.v3.oas.annotations.media.Schema;

public record SignatureSlotLayout(
        @Schema(description = "Left position as percentage (0..100).") double x,
        @Schema(description = "Top position as percentage (0..100).") double y,
        @Schema(description = "Width as percentage (0..100).") double width,
        @Schema(description = "Height as percentage (0..100).") double height
) {
}
