package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.EmbedCodesView;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.PrivacyStateView;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.SignatureCardListResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.SignatureCardRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.SignatureCardView;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.SignatureCatalogResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.SignaturePreviewRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.SignatureModels.SignaturePreviewResponse;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererClientException;
import com.ghostchu.btn.sparkle.service.signature.SignatureCardService;
import com.ghostchu.btn.sparkle.service.signature.SignaturePrivacyWarning;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSettingsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotSchema;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotValidator;
import com.ghostchu.btn.sparkle.service.signature.SignatureStatsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableRegistry;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableResolver.CardStatsSnapshot;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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

import java.util.Base64;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ui/signatures")
@RequiredArgsConstructor
@Tag(name = "Signature Cards", description = "Manage personal modular signature cards and generate embed snippets.")
public class UiSignatureController {
    private static final String CARD_EXAMPLE = """
            {
              "templateId": "1",
              "title": "Main Career Card",
              "slotBindings": {
                "avatar": "user.avatar",
                "title": "user.nickname",
                "stat1": "career.ban"
              },
              "enabled": true
            }
            """;
    private static final String PREVIEW_EXAMPLE = """
            {
              "cardId": "1",
              "templateId": "1",
              "slotBindings": {
                "title": "user.nickname",
                "stat1": "career.ban"
              }
            }
            """;

    private final SignatureCardService cardService;
    private final SignatureSettingsService settingsService;
    private final SignatureVariableRegistry registry;
    private final SignatureSlotValidator slotValidator;
    private final SignatureStatsService statsService;
    private final SignatureRenderService renderService;

    @Operation(
            operationId = "getSignatureCatalog",
            summary = "Load available templates, variable definitions, and current privacy state",
            description = "Returns enabled templates with drag-and-drop slot coordinates, the full variable catalog, global mode status, per-user limit, and the signed-in user's privacy state."
    )
    @GetMapping("/catalog")
    public SignatureCatalogResponse catalog(@AuthenticationPrincipal SparkleUserDetails principal)
            throws BusinessException {
        User user = cardService.requireUser(principal.getUserId());
        UserPrivacySettings privacy = cardService.privacyOf(user.getId());
        var settings = settingsService.get();
        return new SignatureCatalogResponse(
                settings.mode(),
                settings.maxCardsPerUser(),
                settings.cacheTtlSeconds(),
                cardService.listEnabledTemplates(),
                registry.all(),
                new PrivacyStateView(
                        privacy.avatarVisibility().name(),
                        privacy.usernameVisibility().name(),
                        privacy.pointsVisibility().name(),
                        privacy.lifetimeTrafficVisibility().name(),
                        user.isNicknamePubliclyVisible(),
                        user.isAvatarPubliclyVisible()
                )
        );
    }

    @Operation(
            operationId = "listSignatureCards",
            summary = "List the signed-in user's signature cards and aggregated statistics",
            description = "Returns every signature card owned by the signed-in user with individual view/click counters, privacy warnings, and aggregated totals across all cards."
    )
    @GetMapping
    public SignatureCardListResponse list(@AuthenticationPrincipal SparkleUserDetails principal)
            throws BusinessException {
        long userId = principal.getUserId();
        User user = cardService.requireUser(userId);
        UserPrivacySettings privacy = cardService.privacyOf(userId);
        List<UserSignatureCardEntity> cards = cardService.listUserCards(userId);
        Map<Long, SignatureTemplateEntity> templates = cardService.loadTemplateMap(cards);
        long[] totals = statsService.getUserTotalStats(cards);
        List<SignatureCardView> views = cards.stream()
                .map(c -> cardService.toCardView(c, cards, templates, user, privacy))
                .toList();
        return new SignatureCardListResponse(
                views,
                Long.toString(totals[0]),
                Long.toString(totals[1]),
                settingsService.get().maxCardsPerUser()
        );
    }

    @Operation(
            operationId = "createSignatureCard",
            summary = "Create a new signature card",
            description = "Validates slot variable types and enforces the configured per-user limit, then asynchronously pre-warms non-visitor cards after commit."
    )
    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.CREATE, target = Target.NONE)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SignatureCardView create(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = SignatureCardRequest.class),
                            examples = @ExampleObject(name = "createCard", value = CARD_EXAMPLE)))
            @RequestBody SignatureCardRequest request
    ) throws BusinessException {
        long userId = principal.getUserId();
        long templateId = parseId(request.templateId(), "templateId");
        boolean enabled = request.enabled() == null || request.enabled();
        UserSignatureCardEntity entity = cardService.create(
                userId, templateId, request.title(), request.slotBindings(), enabled);
        return buildSingleView(userId, entity);
    }

    @Operation(
            operationId = "updateSignatureCard",
            summary = "Update an existing signature card",
            description = "Validates slot variable types, increments the card config version to invalidate stale caches, and schedules an async pre-warm for non-visitor cards."
    )
    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.UPDATE, target = Target.NONE, targetVariable = "id")
    @PutMapping("/{id}")
    public SignatureCardView update(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @PathVariable("id") long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = SignatureCardRequest.class),
                            examples = @ExampleObject(name = "updateCard", value = CARD_EXAMPLE)))
            @RequestBody SignatureCardRequest request
    ) throws BusinessException {
        long userId = principal.getUserId();
        long templateId = parseId(request.templateId(), "templateId");
        boolean enabled = request.enabled() == null || request.enabled();
        UserSignatureCardEntity entity = cardService.update(
                userId, id, templateId, request.title(), request.slotBindings(), enabled);
        return buildSingleView(userId, entity);
    }

    @Operation(
            operationId = "resetSignatureCardToken",
            summary = "Rotate a signature card's public URL token",
            description = "Replaces the public URL token so previously embedded links stop resolving, while preserving historical view and click counters."
    )
    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.UPDATE, target = Target.NONE, targetVariable = "id")
    @PostMapping("/{id}/reset-token")
    public SignatureCardView resetToken(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @PathVariable("id") long id
    ) throws BusinessException {
        long userId = principal.getUserId();
        UserSignatureCardEntity entity = cardService.resetToken(userId, id);
        return buildSingleView(userId, entity);
    }

    @Operation(
            operationId = "deleteSignatureCard",
            summary = "Delete a signature card",
            description = "Permanently deletes a signature card owned by the signed-in user along with its counters."
    )
    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.DELETE, target = Target.NONE, targetVariable = "id")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @PathVariable("id") long id
    ) throws BusinessException {
        cardService.delete(principal.getUserId(), id);
    }

    @Operation(
            operationId = "previewSignatureCard",
            summary = "Render a live draft preview without incrementing view statistics",
            description = "Validates draft bindings, detects privacy warnings, and renders a live WebP preview via an external renderer without affecting public counters or cache."
    )
    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.IGNORE)
    @PostMapping("/preview")
    public SignaturePreviewResponse preview(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = SignaturePreviewRequest.class),
                            examples = @ExampleObject(name = "previewCard", value = PREVIEW_EXAMPLE)))
            @RequestBody SignaturePreviewRequest request,
            HttpServletRequest httpRequest
    ) throws BusinessException {
        long userId = principal.getUserId();
        User user = cardService.requireUser(userId);
        UserPrivacySettings privacy = cardService.privacyOf(userId);
        long templateId = parseId(request.templateId(), "templateId");
        SignatureTemplateEntity template = cardService.requireEnabledTemplate(templateId);
        List<SignatureSlotSchema> slots = slotValidator.parseSlotsSchema(template.getSlotsSchema());
        Map<String, String> validated = slotValidator.validateAndNormalizeBindings(slots, request.slotBindings());
        List<SignaturePrivacyWarning> warnings = slotValidator.detectPrivacyWarnings(validated, user, privacy);

        List<UserSignatureCardEntity> allCards = cardService.listUserCards(userId);
        CardStatsSnapshot stats = CardStatsSnapshot.ZERO;
        if (request.cardId() != null && !request.cardId().isBlank()) {
            long cardId = parseId(request.cardId(), "cardId");
            UserSignatureCardEntity existing = cardService.requireOwnedCard(userId, cardId);
            stats = statsService.getCardStats(existing, allCards);
        } else {
            long[] totals = statsService.getUserTotalStats(allCards);
            stats = new CardStatsSnapshot(0L, 0L, totals[0], totals[1]);
        }

        try {
            byte[] img = renderService.renderDraftPreview(user, privacy, template, validated, stats, httpRequest);
            String dataUri = "data:image/webp;base64," + Base64.getEncoder().encodeToString(img);
            return new SignaturePreviewResponse(dataUri, warnings);
        } catch (RendererClientException ex) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY,
                    "Signature preview is temporarily unavailable. Please try again later.");
        }
    }

    @Operation(
            operationId = "getSignatureCardEmbedCodes",
            summary = "Generate BBCode, HTML, Markdown, and direct image embed snippets",
            description = "Builds copy-ready BBCode, HTML, Markdown, and direct WebP URL snippets routed through the click-tracking redirect endpoint."
    )
    @GetMapping("/{id}/embed")
    public EmbedCodesView embed(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @PathVariable("id") long id,
            HttpServletRequest request
    ) throws BusinessException {
        UserSignatureCardEntity card = cardService.requireOwnedCard(principal.getUserId(), id);
        return cardService.buildEmbedCodes(card, resolvePublicOrigin(request));
    }

    private SignatureCardView buildSingleView(long userId, UserSignatureCardEntity entity) throws BusinessException {
        User user = cardService.requireUser(userId);
        UserPrivacySettings privacy = cardService.privacyOf(userId);
        List<UserSignatureCardEntity> all = cardService.listUserCards(userId);
        Map<Long, SignatureTemplateEntity> templates = cardService.loadTemplateMap(all);
        return cardService.toCardView(entity, all, templates, user, privacy);
    }

    private static long parseId(String raw, String field) throws BusinessException {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, field + " is required");
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, field + " must be a numeric ID");
        }
    }

    private static String resolvePublicOrigin(HttpServletRequest request) {
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        String forwardedHost = request.getHeader("X-Forwarded-Host");
        String scheme = (forwardedProto != null && !forwardedProto.isBlank())
                ? forwardedProto.split(",")[0].trim()
                : request.getScheme();
        String host = (forwardedHost != null && !forwardedHost.isBlank())
                ? forwardedHost.split(",")[0].trim()
                : request.getHeader("Host");
        if (host == null || host.isBlank()) {
            int port = request.getServerPort();
            boolean defaultPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                    || ("https".equalsIgnoreCase(scheme) && port == 443);
            host = defaultPort ? request.getServerName() : request.getServerName() + ":" + port;
        }
        return scheme + "://" + host;
    }
}
