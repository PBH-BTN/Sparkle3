package com.ghostchu.btn.sparkle.service.renderer;

import org.jetbrains.annotations.Nullable;

import java.util.Map;

public record ExternalRenderRequest(
        String html,
        String css,
        String js,
        int width,
        int height,
        double scaleFactor,
        String format,
        @Nullable String cacheKey,
        @Nullable Integer ttlSeconds,
        Map<String, Object> payload,
        boolean allowDirectRedirect
) {
    public String normalizedFormat() {
        return "png".equalsIgnoreCase(format) ? "png" : "webp";
    }
}
