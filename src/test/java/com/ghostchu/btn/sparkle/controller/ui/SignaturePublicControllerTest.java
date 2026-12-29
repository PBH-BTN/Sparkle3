package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import com.ghostchu.btn.sparkle.service.renderer.RenderCacheDirective;
import com.ghostchu.btn.sparkle.service.signature.SignatureCardService;
import com.ghostchu.btn.sparkle.service.signature.SignatureGlobalMode;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService.RenderOutcome;
import com.ghostchu.btn.sparkle.service.signature.SignatureSettingsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureStatsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SignaturePublicControllerTest {
    @Test
    void handlesTransparentPixelFixedImageAndClickRedirect() {
        SignatureCardService cardService = mock(SignatureCardService.class);
        SignatureTemplateMapper tplMapper = mock(SignatureTemplateMapper.class);
        SignatureSettingsService settings = mock(SignatureSettingsService.class);
        SignatureRenderService renderService = mock(SignatureRenderService.class);
        SignatureStatsService stats = mock(SignatureStatsService.class);
        HttpServletRequest request = mock(HttpServletRequest.class);

        SignaturePublicController controller = new SignaturePublicController(
                cardService, tplMapper, settings, renderService, stats);

        when(settings.get()).thenReturn(new SignatureSettingsService.SignatureSettings(
                SignatureGlobalMode.TRANSPARENT_PIXEL, "", "", 3600, 10));
        var pixel = controller.renderImage("tok1", request);
        assertEquals(HttpStatus.OK, pixel.getStatusCode());
        assertArrayEquals(SignatureRenderService.TRANSPARENT_PIXEL_PNG, pixel.getBody());
        verify(stats, never()).recordView(1L);

        when(settings.get()).thenReturn(new SignatureSettingsService.SignatureSettings(
                SignatureGlobalMode.FIXED_IMAGE, "https://cdn.example.com/banner.png", "", 3600, 10));
        var redirect = controller.renderImage("tok1", request);
        assertEquals(HttpStatus.FOUND, redirect.getStatusCode());
        assertEquals("https://cdn.example.com/banner.png", redirect.getHeaders().getLocation().toString());

        when(cardService.findByPublicToken("tok1")).thenReturn(
                new UserSignatureCardEntity().setId(7L).setUserId(42L).setEnabled(true));
        var click = controller.clickRedirect("tok1");
        assertEquals(HttpStatus.FOUND, click.getStatusCode());
        assertEquals("/user/profile/42", click.getHeaders().getLocation().toString());
        verify(stats).recordClick(7L);
    }

    @Test
    void setsCdnCacheControlAccordingToVariableCachePolicy() {
        SignatureVariableRegistry registry = new SignatureVariableRegistry();
        assertTrue(registry.resolveCacheDirective(List.of("user.nickname", "career.ban")).allowCdnCache());
        assertFalse(registry.resolveCacheDirective(List.of("user.nickname", "visitor.geo")).allowCdnCache());
        assertFalse(registry.resolveCacheDirective(List.of("user.nickname", "signature.views")).allowCdnCache());

        SignatureCardService cardService = mock(SignatureCardService.class);
        SignatureTemplateMapper tplMapper = mock(SignatureTemplateMapper.class);
        SignatureSettingsService settings = mock(SignatureSettingsService.class);
        SignatureRenderService renderService = mock(SignatureRenderService.class);
        SignatureStatsService stats = mock(SignatureStatsService.class);
        HttpServletRequest request = mock(HttpServletRequest.class);

        when(settings.get()).thenReturn(new SignatureSettingsService.SignatureSettings(
                SignatureGlobalMode.NORMAL, "", "", 3600, 10));
        when(cardService.findByPublicToken("tok")).thenReturn(
                new UserSignatureCardEntity().setId(1L).setUserId(2L).setTemplateId(3L).setEnabled(true));
        when(tplMapper.selectById(3L)).thenReturn(new SignatureTemplateEntity().setId(3L).setEnabled(true));
        when(cardService.listUserCards(2L)).thenReturn(List.of());

        SignaturePublicController controller = new SignaturePublicController(
                cardService, tplMapper, settings, renderService, stats);

        when(renderService.renderPublicCard(any(), any(), anyList(), any())).thenReturn(
                new RenderOutcome(new byte[]{1, 2}, null, "image/webp", false,
                        RenderCacheDirective.PUBLIC_CDN_AND_BROWSER, 3600, "\"e1\"", false, false));
        var publicResp = controller.renderImage("tok", request);
        assertEquals("max-age=3600, public", publicResp.getHeaders().getCacheControl());
        assertNull(publicResp.getHeaders().getFirst("CDN-Cache-Control"));

        when(renderService.renderPublicCard(any(), any(), anyList(), any())).thenReturn(
                new RenderOutcome(new byte[]{1, 2}, null, "image/webp", false,
                        RenderCacheDirective.NO_CACHE, 3600, "\"e2\"", false, false));
        var privateResp = controller.renderImage("tok", request);
        assertEquals("no-store, must-revalidate, private", privateResp.getHeaders().getCacheControl());
        assertEquals("no-store", privateResp.getHeaders().getFirst("CDN-Cache-Control"));
    }
}
