package com.ghostchu.btn.sparkle.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminExternalRendererModels.ExternalRendererNodeRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminExternalRendererModels.ExternalRendererNodeView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminExternalRendererModels.ExternalRendererTestResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.entity.ExternalRendererNodeEntity;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.ExternalRendererNodeMapper;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererTarget;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererDeliveryMode;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererLoadBalancer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/admin/external-renderers")
@RequiredArgsConstructor
@Tag(name = "Admin External Renderers", description = "Admin-only cluster management for generic external HTML/CSS/JS renderer nodes.")
public class AdminExternalRendererController {
    private static final String NODE_EXAMPLE = """
            {
              "name": "render-node-1",
              "baseUrl": "http://127.0.0.1:8787",
              "publicBaseUrl": "https://render.example.com",
              "deliveryMode": "DIRECT_REDIRECT",
              "secretKey": "replace-with-shared-secret",
              "baseWeight": 100,
              "timeoutMs": 8000,
              "enabled": true
            }
            """;

    private final ExternalRendererNodeMapper nodeMapper;
    private final ExternalRendererLoadBalancer loadBalancer;
    private final ExternalRendererClient renderClient;

    @Operation(
            operationId = "listExternalRenderers",
            summary = "List all external renderer nodes with live load-balancer telemetry",
            description = "Administrator only. Returns configured nodes with recent success rate, effective routing weight, latency, and cooldown status without exposing HMAC secrets."
    )
    @GetMapping
    public List<ExternalRendererNodeView> list() {
        return nodeMapper.selectList(
                        new QueryWrapper<ExternalRendererNodeEntity>().orderByAsc("id"))
                .stream()
                .map(this::toView)
                .toList();
    }

    @Operation(
            operationId = "createExternalRenderer",
            summary = "Register a new external renderer node",
            description = "Administrator only. Validates the HTTP(S) endpoints and persists a new renderer node with a write-only HMAC secret, then refreshes the load-balancer cache."
    )
    @AuditWrite(module = Module.INTEGRATIONS, operation = OperationAuditModels.Operation.CREATE, target = Target.APPLICATION)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExternalRendererNodeView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ExternalRendererNodeRequest.class),
                            examples = @ExampleObject(name = "createRenderer", value = NODE_EXAMPLE)))
            @RequestBody ExternalRendererNodeRequest request
    ) throws BusinessException {
        String name = requireNonBlank(request.name(), "Renderer name");
        String baseUrl = validateUrl(request.baseUrl(), "Renderer base URL", true);
        String publicBaseUrl = validateUrl(request.publicBaseUrl(), "Public base URL", false);
        ExternalRendererDeliveryMode mode = request.deliveryMode() == null
                ? ExternalRendererDeliveryMode.PROXY : request.deliveryMode();
        String secret = requireNonBlank(request.secretKey(), "Renderer HMAC secret");
        int weight = bounded(request.baseWeight(), 100, 1, 1000);
        int timeoutMs = bounded(request.timeoutMs(), 8000, 1000, 30_000);
        boolean enabled = request.enabled() == null || request.enabled();

        OffsetDateTime now = OffsetDateTime.now();
        ExternalRendererNodeEntity entity = new ExternalRendererNodeEntity()
                .setName(name)
                .setBaseUrl(baseUrl)
                .setPublicBaseUrl(publicBaseUrl)
                .setDeliveryMode(mode.name())
                .setSecretKey(secret)
                .setBaseWeight(weight)
                .setTimeoutMs(timeoutMs)
                .setEnabled(enabled)
                .setCreatedAt(now)
                .setUpdatedAt(now);
        nodeMapper.insert(entity);
        loadBalancer.invalidateNodes();
        return toView(entity);
    }

    @Operation(
            operationId = "updateExternalRenderer",
            summary = "Update an external renderer node",
            description = "Administrator only. Updates node routing and delivery settings, preserving the stored HMAC secret when secretKey is omitted or blank, then invalidates the load-balancer cache."
    )
    @AuditWrite(module = Module.INTEGRATIONS, operation = OperationAuditModels.Operation.UPDATE, target = Target.APPLICATION, targetVariable = "id")
    @PutMapping("/{id}")
    public ExternalRendererNodeView update(
            @PathVariable("id") long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ExternalRendererNodeRequest.class),
                            examples = @ExampleObject(name = "updateRenderer", value = NODE_EXAMPLE)))
            @RequestBody ExternalRendererNodeRequest request
    ) throws BusinessException {
        ExternalRendererNodeEntity entity = nodeMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "External renderer node not found");
        }
        ExternalRendererDeliveryMode mode = request.deliveryMode() == null
                ? ExternalRendererDeliveryMode.fromStringOrDefault(entity.getDeliveryMode(), ExternalRendererDeliveryMode.PROXY)
                : request.deliveryMode();
        entity.setName(requireNonBlank(request.name(), "Renderer name"))
                .setBaseUrl(validateUrl(request.baseUrl(), "Renderer base URL", true))
                .setPublicBaseUrl(validateUrl(request.publicBaseUrl(), "Public base URL", false))
                .setDeliveryMode(mode.name())
                .setBaseWeight(bounded(request.baseWeight(), entity.getBaseWeight(), 1, 1000))
                .setTimeoutMs(bounded(request.timeoutMs(), entity.getTimeoutMs(), 1000, 30_000))
                .setEnabled(request.enabled() == null ? entity.getEnabled() : request.enabled())
                .setUpdatedAt(OffsetDateTime.now());
        if (request.secretKey() != null && !request.secretKey().isBlank()) {
            entity.setSecretKey(request.secretKey().trim());
        }
        nodeMapper.updateById(entity);
        loadBalancer.invalidateNodes();
        return toView(entity);
    }

    @Operation(
            operationId = "deleteExternalRenderer",
            summary = "Delete an external renderer node",
            description = "Administrator only. Removes the renderer node registration and immediately refreshes the load-balancer pool."
    )
    @AuditWrite(module = Module.INTEGRATIONS, operation = OperationAuditModels.Operation.DELETE, target = Target.APPLICATION, targetVariable = "id")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") long id) throws BusinessException {
        if (nodeMapper.deleteById(id) == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "External renderer node not found");
        }
        loadBalancer.invalidateNodes();
    }

    @Operation(
            operationId = "testExternalRenderer",
            summary = "Probe an external renderer node",
            description = "Administrator only. Sends an authenticated GET /v1/status probe to the selected node and returns latency, concurrency, queue depth, metadata store type, and default format."
    )
    @AuditWrite(module = Module.INTEGRATIONS, operation = OperationAuditModels.Operation.IGNORE)
    @PostMapping("/{id}/test")
    public ExternalRendererTestResult test(@PathVariable("id") long id) throws BusinessException {
        ExternalRendererNodeEntity entity = nodeMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "External renderer node not found");
        }
        var result = renderClient.checkStatus(new RendererTarget(
                entity.getId(),
                entity.getName(),
                entity.getBaseUrl(),
                entity.getPublicBaseUrl() == null ? "" : entity.getPublicBaseUrl(),
                ExternalRendererDeliveryMode.fromStringOrDefault(entity.getDeliveryMode(), ExternalRendererDeliveryMode.PROXY),
                entity.getSecretKey(),
                entity.getBaseWeight() == null ? 100 : entity.getBaseWeight(),
                entity.getTimeoutMs() == null ? 8000 : entity.getTimeoutMs()
        ));
        return new ExternalRendererTestResult(
                result.reachable(),
                result.httpStatus(),
                result.latencyMs(),
                result.version(),
                result.metadataStore(),
                result.defaultFormat(),
                result.cachedArtifacts(),
                result.activeRenders(),
                result.maxConcurrency(),
                result.queueDepth(),
                result.error()
        );
    }

    private ExternalRendererNodeView toView(ExternalRendererNodeEntity entity) {
        int weight = entity.getBaseWeight() == null ? 100 : entity.getBaseWeight();
        var t = loadBalancer.telemetry(entity.getId(), weight);
        return new ExternalRendererNodeView(
                Long.toString(entity.getId()),
                entity.getName(),
                entity.getBaseUrl(),
                entity.getPublicBaseUrl() == null ? "" : entity.getPublicBaseUrl(),
                ExternalRendererDeliveryMode.fromStringOrDefault(entity.getDeliveryMode(), ExternalRendererDeliveryMode.PROXY),
                entity.getSecretKey() != null && !entity.getSecretKey().isBlank(),
                weight,
                entity.getTimeoutMs() == null ? 8000 : entity.getTimeoutMs(),
                Boolean.TRUE.equals(entity.getEnabled()),
                t.successRate(),
                t.effectiveWeight(),
                Long.toString(t.totalRequests()),
                Long.toString(t.failedRequests()),
                t.ewmaLatencyMs(),
                t.inCooldown(),
                t.cooldownUntilEpochMs(),
                entity.getUpdatedAt()
        );
    }

    private static String requireNonBlank(String value, String label) throws BusinessException {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, label + " is required");
        }
        return value.trim();
    }

    private static String validateUrl(String raw, String label, boolean required) throws BusinessException {
        String normalized = ExternalRendererClient.normalizeBaseUrl(raw);
        if (normalized.isEmpty()) {
            if (required) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, label + " is required");
            }
            return "";
        }
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, label + " must use http or https");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, label + " must include a host");
            }
            return normalized;
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, label + " is invalid");
        }
    }

    private static int bounded(Integer value, int fallback, int min, int max) {
        if (value == null) return fallback;
        return Math.max(min, Math.min(max, value));
    }
}
