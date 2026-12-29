package com.ghostchu.btn.sparkle.service.renderer;

import org.jetbrains.annotations.Nullable;

public record ExternalRenderResult(
        ExternalRendererDeliveryMode deliveryMode,
        byte @Nullable [] imageBytes,
        @Nullable String redirectUrl,
        String contentType,
        String etag,
        long expiresAtEpochMs,
        long nodeId
) {
    public boolean isRedirect() {
        return deliveryMode == ExternalRendererDeliveryMode.DIRECT_REDIRECT && redirectUrl != null;
    }
}
