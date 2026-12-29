package com.ghostchu.btn.sparkle.controller.admin.dto;

import com.ghostchu.btn.sparkle.service.signature.SignatureGlobalMode;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotSchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

public final class AdminSignatureModels {
    private AdminSignatureModels() {
    }

    public record AdminSignatureSettingsView(
            @Schema(description = "Global signature card serving mode.") SignatureGlobalMode mode,
            @Schema(description = "Fallback image URL used when mode is FIXED_IMAGE.") String fixedImageUrl,
            @Schema(description = "Public token of the signature card used when mode is FIXED_CARD.") String fixedCardToken,
            @Schema(description = "Cache TTL in seconds for generated signature images.") int cacheTtlSeconds,
            @Schema(description = "Maximum number of signature cards each user may create.") int maxCardsPerUser
    ) {
    }

    public record AdminSignatureSettingsRequest(
            @Schema(description = "Global signature card serving mode.") SignatureGlobalMode mode,
            @Schema(description = "Fallback HTTP(S) image URL used when mode is FIXED_IMAGE.") String fixedImageUrl,
            @Schema(description = "Public token of the signature card used when mode is FIXED_CARD.") String fixedCardToken,
            @Schema(description = "Cache TTL in seconds (60..86400).") int cacheTtlSeconds,
            @Schema(description = "Maximum number of signature cards each user may create (1..50).") int maxCardsPerUser
    ) {
    }

    public record ClearCacheResponse(
            @Schema(description = "Number of disk files and Redis cache entries removed.") long deletedKeys
    ) {
    }

    public record AdminSignatureTemplateView(
            @Schema(description = "Template identifier as a decimal string.") String id,
            @Schema(description = "Unique template code.") String code,
            @Schema(description = "Display name of the template.") String name,
            @Schema(description = "Template description shown to users.") String description,
            @Schema(description = "Rendered viewport width in pixels.") int width,
            @Schema(description = "Rendered viewport height in pixels.") int height,
            @Schema(description = "Device pixel scale factor for rendering.") double scaleFactor,
            @Schema(description = "Output image format (webp or png).") String outputFormat,
            @Schema(description = "Slot definitions accepted by this template.") List<SignatureSlotSchema> slots,
            @Schema(description = "Template HTML body fragment.") String htmlTemplate,
            @Schema(description = "Template CSS stylesheet.") String cssContent,
            @Schema(description = "Template JavaScript executed inside the sandboxed renderer.") String jsContent,
            @Schema(description = "Whether this template is shipped as a built-in preset.") boolean builtIn,
            @Schema(description = "Whether this template is enabled for user selection and rendering.") boolean enabled,
            @Schema(description = "Display ordering weight.") int sortOrder,
            @Schema(description = "Template revision number incremented on update.") int version,
            @Schema(description = "Last modification timestamp of the template.") OffsetDateTime updatedAt
    ) {
    }

    public record AdminSignatureTemplateRequest(
            @Schema(description = "Unique template code.") String code,
            @Schema(description = "Display name of the template.") String name,
            @Schema(description = "Template description shown to users.") String description,
            @Schema(description = "Rendered viewport width in pixels (16..1600).") int width,
            @Schema(description = "Rendered viewport height in pixels (16..1200).") int height,
            @Schema(description = "Device pixel scale factor (0.5..3.0).") Double scaleFactor,
            @Schema(description = "Output image format (webp or png).") String outputFormat,
            @Schema(description = "Slot definitions and drag-and-drop layout metadata.") List<SignatureSlotSchema> slots,
            @Schema(description = "Template HTML body fragment.") String htmlTemplate,
            @Schema(description = "Template CSS stylesheet.") String cssContent,
            @Schema(description = "Template JavaScript executed inside the sandboxed renderer.") String jsContent,
            @Schema(description = "Whether this template is enabled.") Boolean enabled,
            @Schema(description = "Display ordering weight.") Integer sortOrder
    ) {
    }

    public record TemplatePreviewResponse(
            @Schema(description = "Rendered preview image encoded as a base64 data URI.") String dataUri
    ) {
    }
}
