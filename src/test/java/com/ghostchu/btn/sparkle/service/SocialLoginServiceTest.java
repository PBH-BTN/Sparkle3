package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.mapper.SocialLoginMapper;
import com.ghostchu.btn.sparkle.service.SocialLoginService.Button;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SocialLoginServiceTest {
    @Test
    void brandDoesNotDependOnInstanceName() {
        assertEquals("telegram", SocialLoginService.brandForEndpoint("https://oauth.telegram.org/auth"));
        assertEquals("microsoft", SocialLoginService.brandForEndpoint("https://login.microsoftonline.com/common/oauth2/v2.0/authorize"));
        assertNull(SocialLoginService.brandForEndpoint("https://oauth.telegram.org.example.net/auth"));
    }

    @Test
    void validatesCustomButtonStyles() {
        assertTrue(new Button("a", "Login", "https://example.org/icon.png", "#abc123", "#FFFFFF", null).valid());
        for (var icon : List.of("javascript:alert(1)", "http://example.org/", "https://user@example.org/")) {
            assertFalse(new Button("a", "Login", icon, null, null, null).valid());
        }
        assertFalse(new Button("a", "Login", null, "url(example)", null, null).valid());
    }

    @Test
    void reorderingRequiresCompleteListAndPreservesInstanceKeys() {
        var mapper = mock(SocialLoginMapper.class);
        var service = spy(new SocialLoginService(mapper, mock()));
        var a = new Button("a", "A", null, null, null, null);
        var b = new Button("b", "B", null, null, null, null);
        doReturn(List.of(a, b)).when(service).buttons();
        assertThrows(ResponseStatusException.class, () -> service.save(List.of(a)));
        assertThrows(ResponseStatusException.class, () -> service.save(List.of(a, a)));
        service.save(List.of(b, a));
        verify(mapper).updateProviderButton(0, "B", null, null, null, "b");
        verify(mapper).updateProviderButton(1, "A", null, null, null, "a");
    }
}
