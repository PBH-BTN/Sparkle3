package com.ghostchu.btn.sparkle.controller.admin.dto;

import com.ghostchu.btn.sparkle.service.signature.SignatureGlobalMode;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotSchema;

import java.time.OffsetDateTime;
import java.util.List;

public final class AdminSignatureModels {
    private AdminSignatureModels() {
    }

    public record AdminSignatureSettingsView(
            SignatureGlobalMode mode,
            String fixedImageUrl,
            String fixedCardToken,
            int cacheTtlSeconds,
            int maxCardsPerUser
    ) {
    }

    public record AdminSignatureSettingsRequest(
            SignatureGlobalMode mode,
            String fixedImageUrl,
            String fixedCardToken,
            int cacheTtlSeconds,
            int maxCardsPerUser
    ) {
    }

    public record ClearCacheResponse(long deletedKeys) {
    }

    public record AdminSignatureTemplateView(
            String id,
            String code,
            String name,
            String description,
            int width,
            int height,
            double scaleFactor,
            String outputFormat,
            List<SignatureSlotSchema> slots,
            String htmlTemplate,
            String cssContent,
            String jsContent,
            boolean builtIn,
            boolean enabled,
            int sortOrder,
            int version,
            OffsetDateTime updatedAt
    ) {
    }

    public record AdminSignatureTemplateRequest(
            String code,
            String name,
            String description,
            int width,
            int height,
            Double scaleFactor,
            String outputFormat,
            List<SignatureSlotSchema> slots,
            String htmlTemplate,
            String cssContent,
            String jsContent,
            Boolean enabled,
            Integer sortOrder
    ) {
    }

    public record TemplatePreviewResponse(String dataUri) {
    }
}
