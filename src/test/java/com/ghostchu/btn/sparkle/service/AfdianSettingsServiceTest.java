package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AfdianSettingsServiceTest {
    private final DatabaseConfigService databaseConfigService = mock(DatabaseConfigService.class);
    private final MockEnvironment environment = new MockEnvironment();
    private final AfdianSettingsService service =
            new AfdianSettingsService(databaseConfigService, environment);

    @Test
    void updatesAndClearsWebhookSecret() throws Exception {
        service.update(
                "creator-1",
                null,
                false,
                "  my-secret-123  ",
                false,
                "https://afdian.com/api/open",
                true,
                42L
        );

        verify(databaseConfigService).updateSensitive(
                AfdianSettingsService.WEBHOOK_SECRET_KEY,
                "my-secret-123",
                42L
        );

        service.update(
                "creator-1",
                null,
                false,
                "ignored-when-clearing",
                true,
                "https://afdian.com/api/open",
                true,
                42L
        );

        verify(databaseConfigService).updateSensitive(
                AfdianSettingsService.WEBHOOK_SECRET_KEY,
                "",
                42L
        );
    }

    @Test
    void leavesWebhookSecretUntouchedWhenBlankAndNotClearing() throws Exception {
        service.update(
                "creator-1",
                null,
                false,
                "   ",
                false,
                "https://afdian.com/api/open",
                true,
                42L
        );

        verify(databaseConfigService, never()).updateSensitive(
                org.mockito.ArgumentMatchers.eq(AfdianSettingsService.WEBHOOK_SECRET_KEY),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any()
        );
    }

    @Test
    void rejectsWebhookSecretWithWhitespaceOrExcessLength() {
        BusinessException whitespace = assertThrows(BusinessException.class, () ->
                service.update(
                        "creator-1",
                        null,
                        false,
                        "bad secret",
                        false,
                        "https://afdian.com/api/open",
                        true,
                        42L
                )
        );
        assertEquals(HttpStatus.BAD_REQUEST, whitespace.getStatusCode());

        BusinessException tooLong = assertThrows(BusinessException.class, () ->
                service.validateWebhookSecret("a".repeat(513))
        );
        assertEquals(HttpStatus.BAD_REQUEST, tooLong.getStatusCode());
    }

    @Test
    void reportsWebhookSecretConfiguredState() {
        when(databaseConfigService.getRawValues(List.of(AfdianSettingsService.WEBHOOK_SECRET_KEY)))
                .thenReturn(Map.of(AfdianSettingsService.WEBHOOK_SECRET_KEY, "xxxyyyzzz"));
        assertEquals("xxxyyyzzz", service.webhookSecret());
        assertTrue(service.webhookSecretConfigured());

        when(databaseConfigService.getRawValues(List.of(AfdianSettingsService.WEBHOOK_SECRET_KEY)))
                .thenReturn(Map.of(AfdianSettingsService.WEBHOOK_SECRET_KEY, "   "));
        assertFalse(service.webhookSecretConfigured());
    }
}
