package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.DatabaseConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SignatureSettingsServiceTest {
    @Test
    void defaultsToNormalModeAndOneHourCache() {
        DatabaseConfigService config = mock(DatabaseConfigService.class);
        when(config.getRawValues(anyList())).thenReturn(Map.of());

        SignatureSettingsService service = new SignatureSettingsService(config);
        var settings = service.get();

        assertEquals(SignatureGlobalMode.NORMAL, settings.mode());
        assertEquals(3600, settings.cacheTtlSeconds());
        assertEquals(10, settings.maxCardsPerUser());
    }

    @Test
    void validatesModesAndBounds() throws Exception {
        DatabaseConfigService config = mock(DatabaseConfigService.class);
        SignatureSettingsService service = new SignatureSettingsService(config);

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class, () ->
                service.update(new SignatureSettingsService.SignatureSettings(
                        SignatureGlobalMode.FIXED_IMAGE, "ftp://invalid/img.png", "", 3600, 10), 1L))
                .getStatusCode());

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class, () ->
                service.update(new SignatureSettingsService.SignatureSettings(
                        SignatureGlobalMode.FIXED_CARD, "", "", 3600, 10), 1L))
                .getStatusCode());

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class, () ->
                service.update(new SignatureSettingsService.SignatureSettings(
                        SignatureGlobalMode.NORMAL, "", "", 10, 10), 1L))
                .getStatusCode());

        var updated = service.update(new SignatureSettingsService.SignatureSettings(
                SignatureGlobalMode.TRANSPARENT_PIXEL, "", "", 1800, 5), 1L);
        assertEquals(SignatureGlobalMode.TRANSPARENT_PIXEL, updated.mode());
        verify(config).update(SignatureSettingsService.KEY_MODE, "TRANSPARENT_PIXEL", 1L);
        verify(config).update(SignatureSettingsService.KEY_CACHE_TTL_SECONDS, "1800", 1L);
    }

    @Test
    void signatureSettingKeysAreNotClassifiedAsSensitive() {
        DatabaseConfigService config = new DatabaseConfigService(
                mock(com.ghostchu.btn.sparkle.mapper.AppConfigEntryMapper.class),
                mock(org.springframework.core.env.Environment.class),
                mock(org.springframework.data.redis.core.RedisTemplate.class)
        );
        assertFalse(config.isSensitiveKey(SignatureSettingsService.KEY_MODE));
        assertFalse(config.isSensitiveKey(SignatureSettingsService.KEY_FIXED_IMAGE_URL));
        assertFalse(config.isSensitiveKey(SignatureSettingsService.KEY_FIXED_CARD_TOKEN));
        assertFalse(config.isSensitiveKey(SignatureSettingsService.KEY_CACHE_TTL_SECONDS));
        assertFalse(config.isSensitiveKey(SignatureSettingsService.KEY_MAX_CARDS_PER_USER));
    }
}
