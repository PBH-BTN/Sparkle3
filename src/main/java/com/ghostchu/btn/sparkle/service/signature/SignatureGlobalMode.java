package com.ghostchu.btn.sparkle.service.signature;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Global signature card serving mode.", enumAsRef = true)
public enum SignatureGlobalMode {
    NORMAL,
    FIXED_IMAGE,
    FIXED_CARD,
    TRANSPARENT_PIXEL;

    public static SignatureGlobalMode fromStringOrDefault(String raw, SignatureGlobalMode fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
