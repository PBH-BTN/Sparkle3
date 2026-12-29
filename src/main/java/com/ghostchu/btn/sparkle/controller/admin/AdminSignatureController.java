package com.ghostchu.btn.sparkle.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminRendererNodeRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminRendererNodeView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminSignatureSettingsRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminSignatureSettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminSignatureTemplateRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminSignatureTemplateView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.ClearCacheResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.RendererTestResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.TemplatePreviewResponse;
import com.ghostchu.btn.sparkle.entity.SignatureRendererNodeEntity;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.SignatureRendererNodeMapper;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import com.ghostchu.btn.sparkle.mapper.UserSignatureCardMapper;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.signature.SignatureBuiltInTemplates;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient.RendererClientException;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient.RendererTarget;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService;
import com.ghostchu.btn.sparkle.service.signature.SignatureRendererLoadBalancer;
import com.ghostchu.btn.sparkle.service.signature.SignatureSettingsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotValidator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;

@RestController
@RequestMapping("/api/admin/signatures")
@RequiredArgsConstructor
@Tag(name = "Admin Signature Cards", description = "Admin-only configuration for signature cards, fallback mode, renderer cluster, and templates.")
public class AdminSignatureController {
    private final SignatureSettingsService settingsService;
    private final SignatureRenderService renderService;
    private final SignatureRendererNodeMapper nodeMapper;
    private final SignatureRendererLoadBalancer loadBalancer;
    private final SignatureRenderClient renderClient;
    private final SignatureTemplateMapper templateMapper;
    private final UserSignatureCardMapper cardMapper;
    private final SignatureSlotValidator slotValidator;
    private final SignatureBuiltInTemplates builtInTemplates;

    @Operation(summary = "Get global signature card settings")
    @GetMapping("/settings")
    public AdminSignatureSettingsView getSettings() {
        var s = settingsService.get();
        return new AdminSignatureSettingsView(
                s.mode(), s.fixedImageUrl(), s.fixedCardToken(), s.cacheTtlSeconds(), s.maxCardsPerUser());
    }

    @Operation(summary = "Update global signature card settings and fallback mode")
    @PutMapping("/settings")
    public AdminSignatureSettingsView updateSettings(
            @AuthenticationPrincipal SparkleUserDetails admin,
            @RequestBody AdminSignatureSettingsRequest request
    ) throws BusinessException {
        var updated = settingsService.update(
                new SignatureSettingsService.SignatureSettings(
                        request.mode(),
                        request.fixedImageUrl(),
                        request.fixedCardToken(),
                        request.cacheTtlSeconds(),
                        request.maxCardsPerUser()
                ),
                admin == null ? null : admin.getUserId()
        );
        return new AdminSignatureSettingsView(
                updated.mode(), updated.fixedImageUrl(), updated.fixedCardToken(),
                updated.cacheTtlSeconds(), updated.maxCardsPerUser());
    }

    @Operation(summary = "Clear all cached signature card images")
    @PostMapping("/cache/clear")
    public ClearCacheResponse clearCache() {
        return new ClearCacheResponse(renderService.clearAllImageCache());
    }

    @Operation(summary = "List remote signature renderer nodes with live load-balancer telemetry")
    @GetMapping("/renderers")
    public List<AdminRendererNodeView> listRenderers() {
        return nodeMapper.selectList(
                        new QueryWrapper<SignatureRendererNodeEntity>().orderByAsc("id"))
                .stream()
                .map(this::toRendererView)
                .toList();
    }

    @Operation(summary = "Create a remote signature renderer node")
    @PostMapping("/renderers")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminRendererNodeView createRenderer(@RequestBody AdminRendererNodeRequest request)
            throws BusinessException {
        String name = requireNonBlank(request.name(), "Renderer name");
        String baseUrl = validateRendererUrl(request.baseUrl());
        String secret = requireNonBlank(request.secretKey(), "Renderer HMAC secret");
        int weight = bounded(request.baseWeight(), 100, 1, 1000);
        int timeoutMs = bounded(request.timeoutMs(), 8000, 1000, 30_000);
        boolean enabled = request.enabled() == null || request.enabled();

        OffsetDateTime now = OffsetDateTime.now();
        SignatureRendererNodeEntity entity = new SignatureRendererNodeEntity()
                .setName(name)
                .setBaseUrl(baseUrl)
                .setSecretKey(secret)
                .setBaseWeight(weight)
                .setTimeoutMs(timeoutMs)
                .setEnabled(enabled)
                .setCreatedAt(now)
                .setUpdatedAt(now);
        nodeMapper.insert(entity);
        loadBalancer.invalidateNodes();
        return toRendererView(entity);
    }

    @Operation(summary = "Update a remote signature renderer node")
    @PutMapping("/renderers/{id}")
    public AdminRendererNodeView updateRenderer(
            @PathVariable("id") long id,
            @RequestBody AdminRendererNodeRequest request
    ) throws BusinessException {
        SignatureRendererNodeEntity entity = nodeMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Renderer node not found");
        }
        entity.setName(requireNonBlank(request.name(), "Renderer name"))
                .setBaseUrl(validateRendererUrl(request.baseUrl()))
                .setBaseWeight(bounded(request.baseWeight(), entity.getBaseWeight(), 1, 1000))
                .setTimeoutMs(bounded(request.timeoutMs(), entity.getTimeoutMs(), 1000, 30_000))
                .setEnabled(request.enabled() == null ? entity.getEnabled() : request.enabled())
                .setUpdatedAt(OffsetDateTime.now());
        if (request.secretKey() != null && !request.secretKey().isBlank()) {
            entity.setSecretKey(request.secretKey().trim());
        }
        nodeMapper.updateById(entity);
        loadBalancer.invalidateNodes();
        return toRendererView(entity);
    }

    @Operation(summary = "Delete a remote signature renderer node")
    @DeleteMapping("/renderers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRenderer(@PathVariable("id") long id) throws BusinessException {
        if (nodeMapper.deleteById(id) == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Renderer node not found");
        }
        loadBalancer.invalidateNodes();
    }

    @Operation(summary = "Probe a remote signature renderer node")
    @PostMapping("/renderers/{id}/test")
    public RendererTestResult testRenderer(@PathVariable("id") long id) throws BusinessException {
        SignatureRendererNodeEntity entity = nodeMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Renderer node not found");
        }
        var result = renderClient.checkStatus(new RendererTarget(
                entity.getId(),
                entity.getName(),
                entity.getBaseUrl(),
                entity.getSecretKey(),
                entity.getBaseWeight() == null ? 100 : entity.getBaseWeight(),
                entity.getTimeoutMs() == null ? 8000 : entity.getTimeoutMs()
        ));
        return new RendererTestResult(
                result.reachable(),
                result.httpStatus(),
                result.latencyMs(),
                result.version(),
                result.activeRenders(),
                result.maxConcurrency(),
                result.queueDepth(),
                result.error()
        );
    }

    @Operation(summary = "List all signature templates")
    @GetMapping("/templates")
    public List<AdminSignatureTemplateView> listTemplates() {
        return templateMapper.selectList(
                        new QueryWrapper<SignatureTemplateEntity>().orderByAsc("sort_order", "id"))
                .stream()
                .map(this::toTemplateView)
                .toList();
    }

    @Operation(summary = "Create a signature template")
    @PostMapping("/templates")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminSignatureTemplateView createTemplate(@RequestBody AdminSignatureTemplateRequest request)
            throws BusinessException {
        validateTemplateRequest(request);
        String code = request.code().trim();
        Long existing = templateMapper.selectCount(
                new QueryWrapper<SignatureTemplateEntity>().eq("code", code));
        if (existing != null && existing > 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "Template code already exists");
        }
        OffsetDateTime now = OffsetDateTime.now();
        SignatureTemplateEntity entity = new SignatureTemplateEntity()
                .setCode(code)
                .setName(request.name().trim())
                .setDescription(request.description() == null ? "" : request.description().trim())
                .setWidth(request.width())
                .setHeight(request.height())
                .setScaleFactor(BigDecimal.valueOf(request.scaleFactor() == null ? 1.0 : request.scaleFactor()))
                .setOutputFormat(normalizeFormat(request.outputFormat()))
                .setSlotsSchema(slotValidator.writeJson(request.slots()))
                .setHtmlTemplate(request.htmlTemplate())
                .setCssContent(request.cssContent() == null ? "" : request.cssContent())
                .setJsContent(request.jsContent() == null ? "" : request.jsContent())
                .setBuiltIn(false)
                .setEnabled(request.enabled() == null || request.enabled())
                .setSortOrder(request.sortOrder() == null ? 100 : request.sortOrder())
                .setVersion(1)
                .setCreatedAt(now)
                .setUpdatedAt(now);
        templateMapper.insert(entity);
        return toTemplateView(entity);
    }

    @Operation(summary = "Update a signature template")
    @PutMapping("/templates/{id}")
    public AdminSignatureTemplateView updateTemplate(
            @PathVariable("id") long id,
            @RequestBody AdminSignatureTemplateRequest request
    ) throws BusinessException {
        SignatureTemplateEntity entity = templateMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Signature template not found");
        }
        validateTemplateRequest(request);
        entity.setName(request.name().trim())
                .setDescription(request.description() == null ? "" : request.description().trim())
                .setWidth(request.width())
                .setHeight(request.height())
                .setScaleFactor(BigDecimal.valueOf(request.scaleFactor() == null ? 1.0 : request.scaleFactor()))
                .setOutputFormat(normalizeFormat(request.outputFormat()))
                .setSlotsSchema(slotValidator.writeJson(request.slots()))
                .setHtmlTemplate(request.htmlTemplate())
                .setCssContent(request.cssContent() == null ? "" : request.cssContent())
                .setJsContent(request.jsContent() == null ? "" : request.jsContent())
                .setEnabled(request.enabled() == null ? entity.getEnabled() : request.enabled())
                .setSortOrder(request.sortOrder() == null ? entity.getSortOrder() : request.sortOrder())
                .setVersion((entity.getVersion() == null ? 1 : entity.getVersion()) + 1)
                .setUpdatedAt(OffsetDateTime.now());
        templateMapper.updateById(entity);
        return toTemplateView(entity);
    }

    @Operation(summary = "Delete a custom signature template not in use")
    @DeleteMapping("/templates/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTemplate(@PathVariable("id") long id) throws BusinessException {
        SignatureTemplateEntity entity = templateMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Signature template not found");
        }
        if (Boolean.TRUE.equals(entity.getBuiltIn())) {
            throw new BusinessException(HttpStatus.CONFLICT, "Built-in templates cannot be deleted");
        }
        if (cardMapper.countByTemplateId(id) > 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "Template is currently used by signature cards");
        }
        templateMapper.deleteById(id);
    }

    @Operation(summary = "Reset a built-in template back to its default definition")
    @PostMapping("/templates/{id}/reset")
    public AdminSignatureTemplateView resetTemplate(@PathVariable("id") long id) throws BusinessException {
        SignatureTemplateEntity entity = templateMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Signature template not found");
        }
        SignatureTemplateEntity defaults = builtInTemplates.findDefinitionAsEntity(entity.getCode())
                .orElseThrow(() -> new BusinessException(HttpStatus.BAD_REQUEST, "Not a built-in template"));
        entity.setName(defaults.getName())
                .setDescription(defaults.getDescription())
                .setWidth(defaults.getWidth())
                .setHeight(defaults.getHeight())
                .setScaleFactor(defaults.getScaleFactor())
                .setOutputFormat(defaults.getOutputFormat())
                .setSlotsSchema(defaults.getSlotsSchema())
                .setHtmlTemplate(defaults.getHtmlTemplate())
                .setCssContent(defaults.getCssContent())
                .setJsContent(defaults.getJsContent())
                .setVersion((entity.getVersion() == null ? 1 : entity.getVersion()) + 1)
                .setUpdatedAt(OffsetDateTime.now());
        templateMapper.updateById(entity);
        return toTemplateView(entity);
    }

    @Operation(summary = "Render a template draft preview with sample values")
    @PostMapping("/templates/preview")
    public TemplatePreviewResponse previewTemplate(@RequestBody AdminSignatureTemplateRequest request)
            throws BusinessException {
        validateTemplateRequest(request);
        SignatureTemplateEntity draft = new SignatureTemplateEntity()
                .setCode(request.code() == null ? "preview" : request.code().trim())
                .setName(request.name())
                .setWidth(request.width())
                .setHeight(request.height())
                .setScaleFactor(BigDecimal.valueOf(request.scaleFactor() == null ? 1.0 : request.scaleFactor()))
                .setOutputFormat(normalizeFormat(request.outputFormat()))
                .setSlotsSchema(slotValidator.writeJson(request.slots()))
                .setHtmlTemplate(request.htmlTemplate())
                .setCssContent(request.cssContent() == null ? "" : request.cssContent())
                .setJsContent(request.jsContent() == null ? "" : request.jsContent());
        try {
            byte[] png = renderService.renderTemplateSamplePreview(draft);
            return new TemplatePreviewResponse("data:image/png;base64," + Base64.getEncoder().encodeToString(png));
        } catch (RendererClientException ex) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY,
                    "Template preview failed: " + ex.getMessage());
        }
    }

    private void validateTemplateRequest(AdminSignatureTemplateRequest request) throws BusinessException {
        if (request == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Template payload is required");
        }
        requireNonBlank(request.name(), "Template name");
        requireNonBlank(request.htmlTemplate(), "Template HTML");
        if (request.width() < 16 || request.width() > 1600 || request.height() < 16 || request.height() > 1200) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Template dimensions out of allowed range");
        }
        if (request.scaleFactor() != null && (request.scaleFactor() < 0.5 || request.scaleFactor() > 3.0)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Scale factor must be between 0.5 and 3.0");
        }
        slotValidator.validateSlotsSchema(request.slots());
    }

    private AdminRendererNodeView toRendererView(SignatureRendererNodeEntity entity) {
        int weight = entity.getBaseWeight() == null ? 100 : entity.getBaseWeight();
        var t = loadBalancer.telemetry(entity.getId(), weight);
        return new AdminRendererNodeView(
                Long.toString(entity.getId()),
                entity.getName(),
                entity.getBaseUrl(),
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

    private AdminSignatureTemplateView toTemplateView(SignatureTemplateEntity entity) {
        return new AdminSignatureTemplateView(
                Long.toString(entity.getId()),
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                entity.getWidth(),
                entity.getHeight(),
                entity.getScaleFactor() == null ? 1.0 : entity.getScaleFactor().doubleValue(),
                entity.getOutputFormat(),
                slotValidator.parseSlotsSchema(entity.getSlotsSchema()),
                entity.getHtmlTemplate(),
                entity.getCssContent(),
                entity.getJsContent(),
                Boolean.TRUE.equals(entity.getBuiltIn()),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getVersion() == null ? 1 : entity.getVersion(),
                entity.getUpdatedAt()
        );
    }

    private static String requireNonBlank(String value, String label) throws BusinessException {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, label + " is required");
        }
        return value.trim();
    }

    private static String validateRendererUrl(String raw) throws BusinessException {
        String normalized = SignatureRenderClient.normalizeBaseUrl(raw);
        if (normalized.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Renderer base URL is required");
        }
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Renderer base URL must use http or https");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Renderer base URL must include a host");
            }
            return normalized;
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Renderer base URL is invalid");
        }
    }

    private static String normalizeFormat(String raw) {
        if ("webp".equalsIgnoreCase(raw)) {
            return "webp";
        }
        return "png";
    }

    private static int bounded(Integer value, int fallback, int min, int max) {
        if (value == null) return fallback;
        return Math.max(min, Math.min(max, value));
    }
}
