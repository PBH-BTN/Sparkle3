package com.ghostchu.btn.sparkle.controller.admin.dto;

import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererDeliveryMode;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

public final class AdminExternalRendererModels {
    private AdminExternalRendererModels() {
    }

    public record ExternalRendererNodeView(
            @Schema(description = "Node identifier as a decimal string.") String id,
            @Schema(description = "Display name of the renderer node.") String name,
            @Schema(description = "Internal HTTP(S) endpoint used by Sparkle 3 for authenticated API calls.") String baseUrl,
            @Schema(description = "Public HTTP(S) origin used when redirecting browsers directly to cached artifacts.") String publicBaseUrl,
            @Schema(description = "Artifact delivery mode used by this node.") ExternalRendererDeliveryMode deliveryMode,
            @Schema(description = "Whether an HMAC secret is stored; plaintext is never returned.") boolean secretConfigured,
            @Schema(description = "Configured base weight for weighted round-robin routing.") int baseWeight,
            @Schema(description = "Per-request timeout in milliseconds.") int timeoutMs,
            @Schema(description = "Whether this node is enabled for traffic.") boolean enabled,
            @Schema(description = "Laplace-smoothed recent success rate between 0 and 1.") double successRate,
            @Schema(description = "Current effective routing weight adjusted by success rate.") int effectiveWeight,
            @Schema(description = "Total requests dispatched to this node as a decimal string.") String totalRequests,
            @Schema(description = "Failed requests recorded for this node as a decimal string.") String failedRequests,
            @Schema(description = "Exponentially weighted moving average latency in milliseconds.") double ewmaLatencyMs,
            @Schema(description = "Whether the node is currently in circuit-breaker cooldown.") boolean inCooldown,
            @Schema(description = "Epoch timestamp in milliseconds when cooldown expires, or 0 if active.") long cooldownUntilEpochMs,
            @Schema(description = "Last modification timestamp of the node configuration.") OffsetDateTime updatedAt
    ) {
    }

    public record ExternalRendererNodeRequest(
            @Schema(description = "Display name of the renderer node.") String name,
            @Schema(description = "Internal HTTP(S) endpoint used by Sparkle 3 for authenticated API calls.") String baseUrl,
            @Schema(description = "Public HTTP(S) origin used in DIRECT_REDIRECT mode; optional for PROXY mode.") String publicBaseUrl,
            @Schema(description = "Artifact delivery mode for this node.") ExternalRendererDeliveryMode deliveryMode,
            @Schema(description = "HMAC shared secret. Optional on update; leave blank to keep the existing secret.") String secretKey,
            @Schema(description = "Configured base weight (1..1000).") Integer baseWeight,
            @Schema(description = "Per-request timeout in milliseconds (1000..30000).") Integer timeoutMs,
            @Schema(description = "Whether this node is enabled for traffic.") Boolean enabled
    ) {
    }

    public record ExternalRendererTestResult(
            @Schema(description = "Whether the renderer responded successfully to the status probe.") boolean reachable,
            @Schema(description = "HTTP status code returned by the node, or 0 on transport failure.") int httpStatus,
            @Schema(description = "Observed probe latency in milliseconds.") long latencyMs,
            @Schema(description = "Reported renderer service version, when available.") String version,
            @Schema(description = "Configured metadata store backend on the renderer (sqlite or redis).") String metadataStore,
            @Schema(description = "Default image output format reported by the renderer.") String defaultFormat,
            @Schema(description = "Number of cached artifacts currently tracked by the renderer.") int cachedArtifacts,
            @Schema(description = "Number of active renders running on the node.") int activeRenders,
            @Schema(description = "Maximum concurrent renders configured on the node.") int maxConcurrency,
            @Schema(description = "Number of queued render requests waiting on the node.") int queueDepth,
            @Schema(description = "Diagnostic error class or HTTP code when unreachable.") String error
    ) {
    }
}
