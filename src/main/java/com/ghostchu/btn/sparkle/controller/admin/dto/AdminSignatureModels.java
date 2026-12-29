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

    public record AdminRendererNodeView(
            String id,
            String name,
            String baseUrl,
            @Schema(description = "Whether an HMAC secret is stored; plaintext is never returned.")
            boolean secretConfigured,
            int baseWeight,
            int timeoutMs,
            boolean enabled,
            double successRate,
            int effectiveWeight,
            String totalRequests,
            String failedRequests,
            double ewmaLatencyMs,
            boolean inCooldown,
            long cooldownUntilEpochMs,
            OffsetDateTime updatedAt
    ) {
    }

    public record AdminRendererNodeRequest(
            String name,
            String baseUrl,
            @Schema(description = "Optional on update; leave blank to keep existing secret.") String secretKey,
            Integer baseWeight,
            Integer timeoutMs,
            Boolean enabled
    ) {
    }

    public record RendererTestResult(
            boolean reachable,
            int httpStatus,
            long latencyMs,
            String version,
            int activeRenders,
            int maxConcurrency,
            int queueDepth,
            String error
    ) {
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
