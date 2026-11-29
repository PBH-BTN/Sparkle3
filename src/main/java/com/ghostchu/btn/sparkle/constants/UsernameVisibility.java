package com.ghostchu.btn.sparkle.constants;

import io.swagger.v3.oas.annotations.media.Schema;
@Schema(description = "Display-name visibility for other users.", enumAsRef = true)
public enum UsernameVisibility {
    @Schema(description = "Show the full display name subject to moderation.")
    FULL,
    @Schema(description = "Show a partially obscured display name subject to moderation.")
    BLURRED
}
