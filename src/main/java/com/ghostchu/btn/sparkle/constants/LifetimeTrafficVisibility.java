package com.ghostchu.btn.sparkle.constants;

import io.swagger.v3.oas.annotations.media.Schema;
@Schema(description = "Visibility of lifetime traffic statistics to other users.", enumAsRef = true)
public enum LifetimeTrafficVisibility {
    @Schema(description = "Display lifetime traffic statistics to other users.")
    SHOW,
    @Schema(description = "Keep lifetime traffic statistics private.")
    HIDDEN
}
