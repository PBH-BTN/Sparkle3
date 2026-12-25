package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SessionImpersonationServiceTest {
    private final IUserService userService = mock(IUserService.class);
    private final SessionImpersonationService service = new SessionImpersonationService(userService);

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void adminCanSwitchToTargetUserAndSwitchBack() throws Exception {
        User admin = new User().setId(1L).setNickname("root-admin").setRole("admin");
        User target = new User().setId(9612L).setNickname("target-user").setRole("user");
        when(userService.getById(1L)).thenReturn(admin);
        when(userService.getById(9612L)).thenReturn(target);

        SparkleUserDetails adminPrincipal = new SparkleUserDetails(admin, null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(adminPrincipal, null, adminPrincipal.getAuthorities())
        );
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true);

        service.start(9612L, adminPrincipal, request);

        assertTrue(service.isImpersonating(request));
        var view = service.current(request);
        assertNotNull(view);
        assertTrue(view.active());
        assertEquals("1", view.originalUserId());
        assertEquals("root-admin", view.originalNickname());

        SecurityContext saved = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertNotNull(saved);
        SparkleUserDetails activePrincipal = (SparkleUserDetails) saved.getAuthentication().getPrincipal();
        assertEquals(9612L, activePrincipal.getUserId());

        // Chained impersonation is rejected while already switched.
        BusinessException nested = assertThrows(
                BusinessException.class,
                () -> service.start(2L, activePrincipal, request)
        );
        assertEquals(HttpStatus.BAD_REQUEST, nested.getStatusCode());

        service.stop(request);

        assertFalse(service.isImpersonating(request));
        assertNull(service.current(request));
        SecurityContext restored = (SecurityContext) request.getSession(false)
                .getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertNotNull(restored);
        SparkleUserDetails restoredPrincipal = (SparkleUserDetails) restored.getAuthentication().getPrincipal();
        assertEquals(1L, restoredPrincipal.getUserId());
    }

    @Test
    void moderatorCannotImpersonate() {
        User moderator = new User().setId(2L).setNickname("mod").setRole("moderator");
        when(userService.getById(2L)).thenReturn(moderator);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true);

        BusinessException error = assertThrows(
                BusinessException.class,
                () -> service.start(9612L, new SparkleUserDetails(moderator, null), request)
        );
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        assertFalse(service.isImpersonating(request));
    }

    @Test
    void rejectsSelfImpersonationMissingTargetAndStopWithoutActiveImpersonation() {
        User admin = new User().setId(1L).setNickname("root-admin").setRole("admin");
        when(userService.getById(1L)).thenReturn(admin);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true);
        SparkleUserDetails adminPrincipal = new SparkleUserDetails(admin, null);

        BusinessException selfError = assertThrows(
                BusinessException.class,
                () -> service.start(1L, adminPrincipal, request)
        );
        assertEquals(HttpStatus.BAD_REQUEST, selfError.getStatusCode());

        BusinessException notFound = assertThrows(
                BusinessException.class,
                () -> service.start(404L, adminPrincipal, request)
        );
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());

        BusinessException notActive = assertThrows(
                BusinessException.class,
                () -> service.stop(request)
        );
        assertEquals(HttpStatus.BAD_REQUEST, notActive.getStatusCode());
    }
}
