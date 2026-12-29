package com.ghostchu.btn.sparkle.controller.admin.dto;

import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererDeliveryMode;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

public final class AdminExternalRendererModels {
    private AdminExternalRendererModels() {
    }

    public record ExternalRendererNodeView(
            String id,
            String name,
            String baseUrl,
            String publicBaseUrl,
            ExternalRendererDeliveryMode deliveryMode,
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

    public record ExternalRendererNodeRequest(
            String name,
            String baseUrl,
            String publicBaseUrl,
            ExternalRendererDeliveryMode deliveryMode,
            @Schema(description = "Optional on update; leave blank to keep existing secret.")
            String secretKey,
            Integer baseWeight,
            Integer timeoutMs,
            Boolean enabled
    ) {
    }

    public record ExternalRendererTestResult(
            boolean reachable,
            int httpStatus,
            long latencyMs,
            String version,
            String metadataStore,
            String defaultFormat,
            int cachedArtifacts,
            int activeRenders,
            int maxConcurrency,
            int queueDepth,
            String error
    ) {
    }
}
