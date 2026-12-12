package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Position of the literal search text in a record field.")
public enum TextMatchMode {
    @Schema(description = "Match the start of the field.")
    PREFIX,
    @Schema(description = "Match anywhere in the field.")
    CONTAINS
}
