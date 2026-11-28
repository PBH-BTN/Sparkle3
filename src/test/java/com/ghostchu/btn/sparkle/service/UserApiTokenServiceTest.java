package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreateApiTokenRequest;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserApiToken;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.UserAccountDeletionRequestMapper;
import com.ghostchu.btn.sparkle.mapper.UserApiTokenMapper;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserApiTokenServiceTest {
    private final UserApiTokenMapper tokens = mock(UserApiTokenMapper.class);
    private final UserMapper users = mock(UserMapper.class);
    private final UserAccountDeletionRequestMapper deletions = mock(UserAccountDeletionRequestMapper.class);
    private final UserApiTokenService service = new UserApiTokenService(tokens, users, deletions);

    @Test
    void createsAnOpaqueCredentialAndStoresOnlyItsDigest() throws Exception {
        var user = new User().setId(42L).setRoles(new String[]{"user", "moderator"});
        when(users.selectForUpdate(42L)).thenReturn(user);

        var result = service.create(42L, new CreateApiTokenRequest(" Scheduled reports ", null));

        var inserted = ArgumentCaptor.forClass(UserApiToken.class);
        verify(tokens).insert(inserted.capture());
        var row = inserted.getValue();
        assertEquals(result.id(), row.getId());
        assertEquals(42L, row.getUserId());
        assertEquals("Scheduled reports", row.getName());
        assertNull(row.getExpiresAt());
        assertTrue(result.token().matches("sbt_[A-Za-z0-9_-]{43}"));
        assertEquals(result.token().substring(0, 12), row.getPrefix());
        assertFalse(result.toString().contains(result.token()));
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(result.token().getBytes(StandardCharsets.US_ASCII)));
        assertEquals(digest, row.getTokenHash());

        when(users.selectByApiTokenHash(digest)).thenReturn(user);
        var principal = service.authenticate(result.token()).orElseThrow();
        assertEquals(42L, principal.getUserId());
        assertEquals("moderator", principal.getUser().getRole());
        assertNull(principal.getOauth2User());

        user.setBannedAt(OffsetDateTime.now().minusMinutes(1));
        assertTrue(service.authenticate(result.token()).isEmpty());
    }

    @Test
    void rejectsMalformedCredentialsWithoutLookingUpAnAccount() {
        assertTrue(service.authenticate(null).isEmpty());
        assertTrue(service.authenticate("sbt_invalid").isEmpty());
        assertTrue(service.authenticate("sbt_" + "!".repeat(43)).isEmpty());
        verifyNoInteractions(tokens, users, deletions);
    }

    @Test
    void rejectsInvalidCreateRequestsAndEnforcesQuota() {
        for (String name : new String[]{null, " ", "a".repeat(81), "bad\0name"}) {
            assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                    () -> service.create(42L, new CreateApiTokenRequest(name, null))).getStatusCode());
        }
        verifyNoInteractions(tokens, users, deletions);
        when(users.selectForUpdate(42L)).thenReturn(new User().setId(42L));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BusinessException.class,
                () -> service.create(42L, new CreateApiTokenRequest("Expired", OffsetDateTime.now().minusDays(1))))
                .getStatusCode());
        when(tokens.countForUser(42L)).thenReturn(25L);
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> service.create(42L, new CreateApiTokenRequest("Over quota", null))).getStatusCode());
    }
}
