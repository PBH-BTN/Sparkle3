package com.ghostchu.btn.sparkle.service.renderer;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "How rendered artifacts are delivered to end users.", enumAsRef = true)
public enum ExternalRendererDeliveryMode {
    @Schema(description = "Renderer returns image bytes to Sparkle 3, which caches and serves them.")
    PROXY,
    @Schema(description = "Renderer stores cached images on its own disk and Sparkle 3 redirects clients to its public URL.")
    DIRECT_REDIRECT;

    public static ExternalRendererDeliveryMode fromStringOrDefault(String raw, ExternalRendererDeliveryMode fallback) {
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
