package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.entity.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminPolicyTest {
    @Test
    void administratorInheritsModeratorAccess() {
        User admin = new User().setId(1L).setRole("admin");

        assertTrue(AdminPolicy.isAdmin(admin));
        assertTrue(AdminPolicy.isModerator(admin) || AdminPolicy.hasModeratorAccess(admin));
        assertTrue(AdminPolicy.hasModeratorAccess(admin));
        assertTrue(AdminPolicy.authorities(admin).stream()
                .anyMatch(authority -> AdminPolicy.MODERATOR_AUTHORITY.equals(
                        authority.getAuthority()
                )));
    }

    @Test
    void moderatorIsRestrictedToWhitelistedBackendModules() {
        User moderator = new User().setId(2L).setRole("moderator");

        assertFalse(AdminPolicy.isAdmin(moderator));
        assertTrue(AdminPolicy.hasModeratorAccess(moderator));
        assertTrue(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/tasks"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/tasks/member-platform-sync/run"));
        assertFalse(AdminPolicy.canAccessModeratorModule("PUT", "/api/admin/notices/12"));
        assertTrue(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/userapps/91/ban"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/messages"));
        assertTrue(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/ban-submissions"));
        assertTrue(AdminPolicy.canAccessModeratorModule("GET", "/admin/ban-submissions"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/users"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/settings"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/admin/bt-extensions"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/bt-extensions"));
        assertFalse(AdminPolicy.canAccessModeratorModule("PUT", "/api/admin/bt-extensions"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/bt-extensions/classifier"));
        assertFalse(AdminPolicy.canAccessModeratorModule("PUT", "/api/admin/bt-extensions/classifier"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/bt-extensions/classifier/preview"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/bt-extensions/classifier/torrents/1"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/afdian/message-license-import"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/afdian/message-license-import/match"));
        assertTrue(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/abuseipdb/metadata"));
        assertTrue(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/abuseipdb/templates"));
        assertTrue(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/abuseipdb/templates/preview"));
        assertTrue(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/abuseipdb/reports/single"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/admin/abuseipdb"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/abuseipdb/settings"));
        assertFalse(AdminPolicy.canAccessModeratorModule("PUT", "/api/admin/abuseipdb/settings"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/abuseipdb/test-connection"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/abuseipdb/templates"));
        assertFalse(AdminPolicy.canAccessModeratorModule("PUT", "/api/admin/abuseipdb/templates/1"));
        assertFalse(AdminPolicy.canAccessModeratorModule("DELETE", "/api/admin/abuseipdb/templates/1"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/abuseipdb/policies"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/abuseipdb/policies"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/abuseipdb/reports/bulk"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/abuseipdb/reports/bulk/preview"));
        assertFalse(AdminPolicy.canAccessModeratorModule("GET", "/api/admin/abuseipdb/batches"));
        assertFalse(AdminPolicy.canAccessModeratorModule("POST", "/api/admin/abuseipdb/batches/1/retry"));
    }

    @Test
    void suspendedModeratorLosesAccess() {
        User moderator = new User()
                .setId(3L)
                .setRole("moderator")
                .setBannedAt(java.time.OffsetDateTime.now());

        assertFalse(AdminPolicy.hasModeratorAccess(moderator));
    }
}
