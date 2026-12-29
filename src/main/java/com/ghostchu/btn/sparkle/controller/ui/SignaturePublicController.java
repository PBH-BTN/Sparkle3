package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import com.ghostchu.btn.sparkle.service.signature.SignatureCardService;
import com.ghostchu.btn.sparkle.service.signature.SignatureGlobalMode;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService.RenderOutcome;
import com.ghostchu.btn.sparkle.service.signature.SignatureSettingsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureStatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/sig")
@RequiredArgsConstructor
@Tag(name = "Signature Cards (Public)", description = "Public signature card image rendering and click redirect endpoints.")
public class SignaturePublicController {
    private final SignatureCardService cardService;
    private final SignatureTemplateMapper templateMapper;
    private final SignatureSettingsService settingsService;
    private final SignatureRenderService renderService;
    private final SignatureStatsService statsService;

    @Operation(
            operationId = "renderPublicSignatureCard",
            summary = "Render a public signature card image",
            description = "Public endpoint. Respects the global fallback mode (NORMAL, FIXED_IMAGE, FIXED_CARD, TRANSPARENT_PIXEL), serves cached WebP bytes or 302-redirects to an external renderer node, and records view statistics."
    )
    @GetMapping({"/{token}.webp", "/{token}.png", "/{token}"})
    public ResponseEntity<byte[]> renderImage(
            @PathVariable("token") String token,
            HttpServletRequest request
    ) {
        SignatureSettingsService.SignatureSettings settings = settingsService.get();
        SignatureGlobalMode mode = settings.mode();

        if (mode == SignatureGlobalMode.TRANSPARENT_PIXEL) {
            return transparentResponse();
        }
        if (mode == SignatureGlobalMode.FIXED_IMAGE) {
            String target = settings.fixedImageUrl();
            if (target == null || target.isBlank()) {
                return transparentResponse();
            }
            return ResponseEntity.status(HttpStatus.FOUND)
                    .cacheControl(CacheControl.noCache().cachePublic())
                    .location(URI.create(target))
                    .build();
        }

        UserSignatureCardEntity card;
        boolean recordStats = true;
        if (mode == SignatureGlobalMode.FIXED_CARD) {
            card = cardService.findByPublicToken(settings.fixedCardToken());
            recordStats = false;
            if (card == null) {
                return transparentResponse();
            }
        } else {
            card = cardService.findByPublicToken(token);
            if (card == null) {
                return ResponseEntity.notFound().build();
            }
            if (!Boolean.TRUE.equals(card.getEnabled())) {
                return transparentResponse();
            }
        }

        SignatureTemplateEntity template = templateMapper.selectById(card.getTemplateId());
        if (template == null || !Boolean.TRUE.equals(template.getEnabled())) {
            return transparentResponse();
        }

        if (recordStats) {
            statsService.recordView(card.getId());
        }
        List<UserSignatureCardEntity> allOwnerCards = cardService.listUserCards(card.getUserId());
        RenderOutcome outcome = renderService.renderPublicCard(card, template, allOwnerCards, request);

        boolean allowCdn = !outcome.fallback() && outcome.cacheDirective().allowCdnCache();
        CacheControl cacheControl = outcome.fallback()
                ? CacheControl.noStore().cachePrivate().mustRevalidate()
                : outcome.cacheDirective().toSpringCacheControl(outcome.maxAgeSeconds());

        if (outcome.redirectUrl() != null && !outcome.redirectUrl().isBlank()) {
            var builder = ResponseEntity.status(HttpStatus.FOUND)
                    .cacheControl(cacheControl)
                    .location(URI.create(outcome.redirectUrl()));
            if (!allowCdn) {
                builder.header("CDN-Cache-Control", "no-store");
            }
            return builder.build();
        }

        var builder = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(outcome.contentType()))
                .cacheControl(cacheControl)
                .eTag(outcome.etag());
        if (!allowCdn) {
            builder.header("CDN-Cache-Control", "no-store");
        }
        return builder.body(outcome.imageBytes());
    }

    @Operation(
            operationId = "redirectPublicSignatureClick",
            summary = "Track signature card click and redirect to the owner profile",
            description = "Public endpoint. Increments the card's click counter when enabled and issues a 302 redirect to /user/profile/{uid} (or / if the token does not exist)."
    )
    @GetMapping("/{token}/click")
    public ResponseEntity<Void> clickRedirect(@PathVariable("token") String token) {
        UserSignatureCardEntity card = cardService.findByPublicToken(token);
        if (card == null) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .location(URI.create("/"))
                    .build();
        }
        if (Boolean.TRUE.equals(card.getEnabled())) {
            statsService.recordClick(card.getId());
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .location(URI.create("/user/profile/" + card.getUserId()))
                .build();
    }

    private ResponseEntity<byte[]> transparentResponse() {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noCache())
                .body(SignatureRenderService.TRANSPARENT_PIXEL_PNG);
    }
}
