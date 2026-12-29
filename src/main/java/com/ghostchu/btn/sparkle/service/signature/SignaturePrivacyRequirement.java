package com.ghostchu.btn.sparkle.service.signature;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Privacy visibility prerequisite for a signature variable.", enumAsRef = true)
public enum SignaturePrivacyRequirement {
    NONE,
    NICKNAME_PUBLIC,
    AVATAR_PUBLIC,
    POINTS_PUBLIC,
    CAREER_PUBLIC
}
