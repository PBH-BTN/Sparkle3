package com.ghostchu.btn.sparkle.controller.ui;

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
import com.ghostchu.btn.sparkle.service.signature.SignatureCardService;
import com.ghostchu.btn.sparkle.service.signature.SignaturePrivacyWarning;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererClientException;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSettingsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotSchema;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotValidator;
import com.ghostchu.btn.sparkle.service.signature.SignatureStatsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableRegistry;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableResolver.CardStatsSnapshot;
import io.swagger.v3.oas.annotations.Operation;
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
    private final SignatureCardService cardService;
    private final SignatureSettingsService settingsService;
    private final SignatureVariableRegistry registry;
    private final SignatureSlotValidator slotValidator;
    private final SignatureStatsService statsService;
    private final SignatureRenderService renderService;

    @Operation(summary = "Load available templates, variable definitions, and current privacy state")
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

    @Operation(summary = "List the signed-in user's signature cards and aggregated statistics")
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

    @Operation(summary = "Create a new signature card")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SignatureCardView create(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @RequestBody SignatureCardRequest request
    ) throws BusinessException {
        long userId = principal.getUserId();
        long templateId = parseId(request.templateId(), "templateId");
        boolean enabled = request.enabled() == null || request.enabled();
        UserSignatureCardEntity entity = cardService.create(
                userId, templateId, request.title(), request.slotBindings(), enabled);
        return buildSingleView(userId, entity);
    }

    @Operation(summary = "Update an existing signature card")
    @PutMapping("/{id}")
    public SignatureCardView update(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @PathVariable("id") long id,
            @RequestBody SignatureCardRequest request
    ) throws BusinessException {
        long userId = principal.getUserId();
        long templateId = parseId(request.templateId(), "templateId");
        boolean enabled = request.enabled() == null || request.enabled();
        UserSignatureCardEntity entity = cardService.update(
                userId, id, templateId, request.title(), request.slotBindings(), enabled);
        return buildSingleView(userId, entity);
    }

    @Operation(summary = "Rotate a signature card's public URL token")
    @PostMapping("/{id}/reset-token")
    public SignatureCardView resetToken(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @PathVariable("id") long id
    ) throws BusinessException {
        long userId = principal.getUserId();
        UserSignatureCardEntity entity = cardService.resetToken(userId, id);
        return buildSingleView(userId, entity);
    }

    @Operation(summary = "Delete a signature card")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @PathVariable("id") long id
    ) throws BusinessException {
        cardService.delete(principal.getUserId(), id);
    }

    @Operation(summary = "Render a live draft preview without incrementing view statistics")
    @PostMapping("/preview")
    public SignaturePreviewResponse preview(
            @AuthenticationPrincipal SparkleUserDetails principal,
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

    @Operation(summary = "Generate BBCode, HTML, Markdown, and direct image embed snippets")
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
