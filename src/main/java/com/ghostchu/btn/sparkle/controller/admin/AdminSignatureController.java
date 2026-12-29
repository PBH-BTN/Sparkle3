package com.ghostchu.btn.sparkle.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminSignatureSettingsRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminSignatureSettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminSignatureTemplateRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.AdminSignatureTemplateView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.ClearCacheResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSignatureModels.TemplatePreviewResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import com.ghostchu.btn.sparkle.mapper.UserSignatureCardMapper;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererClientException;
import com.ghostchu.btn.sparkle.service.signature.SignatureBuiltInTemplates;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSettingsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotValidator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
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
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;

@RestController
@RequestMapping("/api/admin/signatures")
@RequiredArgsConstructor
@Tag(name = "Admin Signature Cards", description = "Admin-only configuration for signature cards, fallback mode, and templates.")
public class AdminSignatureController {
    private static final String SETTINGS_EXAMPLE = """
            {
              "mode": "NORMAL",
              "fixedImageUrl": "",
              "fixedCardToken": "",
              "cacheTtlSeconds": 3600,
              "maxCardsPerUser": 10
            }
            """;
    private static final String TEMPLATE_EXAMPLE = """
            {
              "code": "custom-dark",
              "name": "Custom Dark Card",
              "description": "Minimal dark signature layout",
              "width": 640,
              "height": 160,
              "scaleFactor": 1.0,
              "outputFormat": "webp",
              "slots": [
                {
                  "slotKey": "title",
                  "label": "Title",
                  "description": "Header text",
                  "allowedTypes": ["TEXT"],
                  "required": true,
                  "defaultVariable": "user.nickname",
                  "layout": { "x": 5, "y": 20, "width": 50, "height": 30 }
                }
              ],
              "htmlTemplate": "<div id='s-title'></div>",
              "cssContent": "body { background: #0f172a; color: #fff; }",
              "jsContent": "window.__SIG_READY__();",
              "enabled": true,
              "sortOrder": 10
            }
            """;

    private final SignatureSettingsService settingsService;
    private final SignatureRenderService renderService;
    private final SignatureTemplateMapper templateMapper;
    private final UserSignatureCardMapper cardMapper;
    private final SignatureSlotValidator slotValidator;
    private final SignatureBuiltInTemplates builtInTemplates;

    @Operation(
            operationId = "getAdminSignatureSettings",
            summary = "Get global signature card settings",
            description = "Administrator only. Returns the active global fallback mode, cache TTL, and per-user signature card limit."
    )
    @GetMapping("/settings")
    public AdminSignatureSettingsView getSettings() {
        var s = settingsService.get();
        return new AdminSignatureSettingsView(
                s.mode(), s.fixedImageUrl(), s.fixedCardToken(), s.cacheTtlSeconds(), s.maxCardsPerUser());
    }

    @Operation(
            operationId = "updateAdminSignatureSettings",
            summary = "Update global signature card settings and fallback mode",
            description = "Administrator only. Validates mode prerequisites, cache TTL bounds, and per-user card limits, then persists the hot-reloadable configuration."
    )
    @AuditWrite(module = Module.CONTENT, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS)
    @PutMapping("/settings")
    public AdminSignatureSettingsView updateSettings(
            @AuthenticationPrincipal SparkleUserDetails admin,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = AdminSignatureSettingsRequest.class),
                            examples = @ExampleObject(name = "signatureSettings", value = SETTINGS_EXAMPLE)))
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

    @Operation(
            operationId = "clearSignatureCache",
            summary = "Clear all cached signature card images from disk and Redis",
            description = "Administrator only. Deletes cached image files under data/usersignatures and clears Redis redirect cache entries."
    )
    @AuditWrite(module = Module.CONTENT, operation = OperationAuditModels.Operation.EXECUTE, target = Target.SETTINGS)
    @PostMapping("/cache/clear")
    public ClearCacheResponse clearCache() {
        return new ClearCacheResponse(renderService.clearAllImageCache());
    }

    @Operation(
            operationId = "listAdminSignatureTemplates",
            summary = "List all signature templates",
            description = "Administrator only. Returns built-in and custom templates including HTML, CSS, JS source and slot layout definitions."
    )
    @GetMapping("/templates")
    public List<AdminSignatureTemplateView> listTemplates() {
        return templateMapper.selectList(
                        new QueryWrapper<SignatureTemplateEntity>().orderByAsc("sort_order", "id"))
                .stream()
                .map(this::toTemplateView)
                .toList();
    }

    @Operation(
            operationId = "createAdminSignatureTemplate",
            summary = "Create a signature template",
            description = "Administrator only. Validates dimensions, scale factor, and slot schema before persisting a new custom template."
    )
    @AuditWrite(module = Module.CONTENT, operation = OperationAuditModels.Operation.CREATE, target = Target.SETTINGS)
    @PostMapping("/templates")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminSignatureTemplateView createTemplate(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = AdminSignatureTemplateRequest.class),
                            examples = @ExampleObject(name = "createTemplate", value = TEMPLATE_EXAMPLE)))
            @RequestBody AdminSignatureTemplateRequest request
    ) throws BusinessException {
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

    @Operation(
            operationId = "updateAdminSignatureTemplate",
            summary = "Update a signature template",
            description = "Administrator only. Validates the updated definition and increments template version so cached images refresh automatically."
    )
    @AuditWrite(module = Module.CONTENT, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS, targetVariable = "id")
    @PutMapping("/templates/{id}")
    public AdminSignatureTemplateView updateTemplate(
            @PathVariable("id") long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = AdminSignatureTemplateRequest.class),
                            examples = @ExampleObject(name = "updateTemplate", value = TEMPLATE_EXAMPLE)))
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

    @Operation(
            operationId = "deleteAdminSignatureTemplate",
            summary = "Delete a custom signature template not in use",
            description = "Administrator only. Rejects deleting built-in presets or templates referenced by existing user signature cards."
    )
    @AuditWrite(module = Module.CONTENT, operation = OperationAuditModels.Operation.DELETE, target = Target.SETTINGS, targetVariable = "id")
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

    @Operation(
            operationId = "resetAdminSignatureTemplate",
            summary = "Reset a built-in template back to its default definition",
            description = "Administrator only. Restores HTML, CSS, JS, dimensions, and slot schema for a built-in template and bumps its version."
    )
    @AuditWrite(module = Module.CONTENT, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS, targetVariable = "id")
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

    @Operation(
            operationId = "previewAdminSignatureTemplate",
            summary = "Render a template draft preview with sample values",
            description = "Administrator only. Sends the draft template with built-in sample variable values to an external renderer and returns a base64 data URI without persisting changes."
    )
    @AuditWrite(module = Module.CONTENT, operation = OperationAuditModels.Operation.IGNORE)
    @PostMapping("/templates/preview")
    public TemplatePreviewResponse previewTemplate(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = AdminSignatureTemplateRequest.class),
                            examples = @ExampleObject(name = "previewTemplate", value = TEMPLATE_EXAMPLE)))
            @RequestBody AdminSignatureTemplateRequest request
    ) throws BusinessException {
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
            byte[] img = renderService.renderTemplateSamplePreview(draft);
            return new TemplatePreviewResponse("data:image/webp;base64," + Base64.getEncoder().encodeToString(img));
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

    private static String normalizeFormat(String raw) {
        if ("png".equalsIgnoreCase(raw)) {
            return "png";
        }
        return "webp";
    }
}
