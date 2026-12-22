package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SwarmVisibilityTest {
    @Test
    void checksCurrentRolesAndKeepsApplicationIdentitySeparate() {
        var users = mock(UserMapper.class);
        var visibility = new SwarmVisibility(users);
        var principal = mock(SparkleUserDetails.class);
        when(principal.getUserId()).thenReturn(1L);
        var viewer = new User().setRoles(new String[]{"moderator"});
        when(users.selectById(1L)).thenReturn(viewer);
        when(users.selectById(2L)).thenReturn(new User().setRoles(new String[]{"user"}));
        var app = new Userapp().setOwner(2L);
        try {
            assertFalse(visibility.currentViewer());
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
            assertTrue(visibility.currentViewer());
            assertFalse(visibility.applicationViewer(app));
            app.setOwner(1L);
            assertTrue(visibility.applicationViewer(app));
            viewer.setRoles(new String[]{"user"});
            assertFalse(visibility.currentViewer());
            assertFalse(visibility.applicationViewer(app));
            viewer.setRoles(new String[]{"admin"});
            assertTrue(visibility.currentViewer());
            app.setBannedAt(OffsetDateTime.now());
            assertFalse(visibility.applicationViewer(app));
            viewer.setBannedAt(OffsetDateTime.now());
            assertFalse(visibility.currentViewer());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
