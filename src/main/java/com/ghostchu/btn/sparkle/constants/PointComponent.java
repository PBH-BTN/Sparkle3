package com.ghostchu.btn.sparkle.constants;

import io.swagger.v3.oas.annotations.media.Schema;
@Schema(description = "Fixed or dynamic classification of a points award.", enumAsRef = true)
public enum PointComponent {
    @Schema(description = "Fixed awards calculated under the applicable activity rule and caps.")
    FIXED,
    @Schema(description = "Awards calculated from qualifying traffic or swarm activity.")
    DYNAMIC
}
