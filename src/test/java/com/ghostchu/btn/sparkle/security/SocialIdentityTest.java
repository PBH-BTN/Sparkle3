package com.ghostchu.btn.sparkle.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.util.Map;

import static com.ghostchu.btn.sparkle.security.SocialIdentity.Provider.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SocialIdentityTest {
    @Test
    void keepsLargeIdsAndSeparatesInstances() {
        var user = mock(OAuth2User.class);
        when(user.getAttributes()).thenReturn(Map.of("data", Map.of("id", 9007199254740993L), "id", "42"));
        var x = SocialIdentity.authenticated(X, "x-one", user, null);
        assertEquals("9007199254740993", x.subject());
        assertNotEquals(x, SocialIdentity.authenticated(X, "x-two", user, null));
        assertEquals("42", SocialIdentity.authenticated(FACEBOOK, "fb", user, null).subject());
        assertThrows(IllegalArgumentException.class, () -> SocialIdentity.authenticated(TELEGRAM, "tg", user, null));
    }

    @Test
    void rejectsMissingLossyAndAnonymizedIds() {
        for (Object value : new Object[]{"0", " ", 1.0, true, Map.of()}) {
            assertThrows(IllegalArgumentException.class,
                    () -> SocialIdentity.mapped("one", Map.of("id", value), "id"));
        }
        assertThrows(IllegalArgumentException.class, () -> SocialIdentity.mapped("one", Map.of(), "missing"));
    }
}
