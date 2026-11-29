package com.ghostchu.btn.sparkle.constants;

import io.swagger.v3.oas.annotations.media.Schema;
@Schema(description = "Avatar visibility for other users.", enumAsRef = true)
public enum AvatarVisibility {
    @Schema(description = "Show the original avatar to other users.")
    ORIGINAL,
    @Schema(description = "Show a blurred avatar to other users.")
    BLURRED,
    @Schema(description = "Hide the avatar from other users.")
    HIDDEN
}
