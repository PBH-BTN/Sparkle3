package com.ghostchu.btn.sparkle.constants;

import io.swagger.v3.oas.annotations.media.Schema;
@Schema(description = "Visibility of the points balance to other users.", enumAsRef = true)
public enum PointsVisibility {
    @Schema(description = "Display the points balance to other users.")
    SHOW,
    @Schema(description = "Keep the points balance private.")
    HIDDEN
}
