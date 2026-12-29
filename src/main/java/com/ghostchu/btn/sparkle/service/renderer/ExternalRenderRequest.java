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
        boolean allowDirectRedirect,
        @Nullable RenderCacheDirective cacheDirective
) {
    public ExternalRenderRequest(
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
        this(html, css, js, width, height, scaleFactor, format, cacheKey, ttlSeconds, payload,
                allowDirectRedirect, RenderCacheDirective.PUBLIC_CDN_AND_BROWSER);
    }

    public String normalizedFormat() {
        return "png".equalsIgnoreCase(format) ? "png" : "webp";
    }

    public RenderCacheDirective effectiveCacheDirective() {
        return cacheDirective == null ? RenderCacheDirective.PUBLIC_CDN_AND_BROWSER : cacheDirective;
    }
}
