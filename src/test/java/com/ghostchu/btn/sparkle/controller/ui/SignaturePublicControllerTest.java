package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import com.ghostchu.btn.sparkle.service.signature.SignatureCardService;
import com.ghostchu.btn.sparkle.service.signature.SignatureGlobalMode;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderService;
import com.ghostchu.btn.sparkle.service.signature.SignatureSettingsService;
import com.ghostchu.btn.sparkle.service.signature.SignatureStatsService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
}
