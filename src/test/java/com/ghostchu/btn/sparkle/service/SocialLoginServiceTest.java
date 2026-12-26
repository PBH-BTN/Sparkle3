package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.service.SocialLoginService.Button;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SocialLoginServiceTest {
    @Test
    void validatesCustomButtonStyles() {
        assertTrue(new Button("a", "Login", "https://example.org/icon.png", "#abc123", "#FFFFFF").valid());
        for (var icon : List.of("javascript:alert(1)", "http://example.org/", "https://user@example.org/")) {
            assertFalse(new Button("a", "Login", icon, null, null).valid());
        }
        assertFalse(new Button("a", "Login", null, "url(example)", null).valid());
    }

    @Test
    void reorderingRequiresCompleteListAndPreservesInstanceKeys() {
        var jdbc = mock(JdbcTemplate.class);
        var service = spy(new SocialLoginService(jdbc));
        var a = new Button("a", "A", null, null, null);
        var b = new Button("b", "B", null, null, null);
        doReturn(List.of(a, b)).when(service).buttons();
        assertThrows(ResponseStatusException.class, () -> service.save(List.of(a)));
        assertThrows(ResponseStatusException.class, () -> service.save(List.of(a, a)));
        service.save(List.of(b, a));
        verify(jdbc).update(contains("sort_order"), eq(0), eq("B"), isNull(), isNull(), isNull(), eq("b"));
        verify(jdbc).update(contains("sort_order"), eq(1), eq("A"), isNull(), isNull(), isNull(), eq("a"));
    }
}
