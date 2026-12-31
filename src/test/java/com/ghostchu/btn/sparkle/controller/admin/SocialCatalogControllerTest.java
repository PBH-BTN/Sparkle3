package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.ui.SocialBindingController;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.SessionImpersonationService;
import com.ghostchu.btn.sparkle.service.SocialBindingService;
import com.ghostchu.btn.sparkle.service.SocialCatalog;
import com.ghostchu.btn.sparkle.service.SocialLoginTasks;
import com.ghostchu.btn.sparkle.service.SocialProtocols;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SocialCatalogControllerTest {

    @Test
    void verifyAllowsAdminSessionWithoutRecentLoginMarker() {
        var catalog = mock(SocialCatalog.class);
        var controller = new SocialCatalogController(catalog, mock(SocialLoginTasks.class), mock(SocialProtocols.class));
        var principal = new SparkleUserDetails(new User().setId(90001L).setRole("admin"), null);

        var session = new MockHttpSession();
        controller.verify(principal, session, "microsoft", 1);
        assertInstanceOf(SocialCatalogController.Test.class,
                session.getAttribute(SocialCatalogController.Test.class.getName()));
        verify(catalog).version("microsoft", 1);

        var expiredSession = new MockHttpSession();
        expiredSession.setAttribute(SocialBindingController.RECENT,
                new SocialBindingController.Intent(90001L, "github", 1L, false));
        controller.verify(principal, expiredSession, "microsoft", 2);
        assertInstanceOf(SocialCatalogController.Test.class,
                expiredSession.getAttribute(SocialCatalogController.Test.class.getName()));
        verify(catalog).version("microsoft", 2);
    }

    @Test
    void verifyStillRejectsInvalidVersionImpersonationAndConflictingFlows() {
        var catalog = mock(SocialCatalog.class);
        var controller = new SocialCatalogController(catalog, mock(SocialLoginTasks.class), mock(SocialProtocols.class));
        var principal = new SparkleUserDetails(new User().setId(90001L).setRole("admin"), null);

        var exInvalid = assertThrows(ResponseStatusException.class,
                () -> controller.verify(principal, new MockHttpSession(), "microsoft", 0));
        assertEquals(HttpStatus.FORBIDDEN, exInvalid.getStatusCode());

        var impersonated = new MockHttpSession();
        impersonated.setAttribute(SessionImpersonationService.ORIGINAL_USER_ID_ATTR, 1L);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> controller.verify(principal, impersonated, "microsoft", 1)).getStatusCode());

        var linking = new MockHttpSession();
        linking.setAttribute(SocialBindingController.INTENT,
                new SocialBindingController.Intent(90001L, "github", Instant.now().getEpochSecond() + 300, false));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> controller.verify(principal, linking, "microsoft", 1)).getStatusCode());

        var deleting = new MockHttpSession();
        deleting.setAttribute(UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE, new Object());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> controller.verify(principal, deleting, "microsoft", 1)).getStatusCode());
    }

    @Test
    void prepareSkipsRecentLoginOnlyForAdminVerification() {
        var service = mock(SocialBindingService.class);
        var principal = new SparkleUserDetails(new User().setId(90001L).setRole("admin"), null);
        when(service.options(90001L, true)).thenReturn(
                List.of(new SocialBindingService.Option("corp", "Corp", false, false, "oidc")));
        when(service.options(90001L, false)).thenReturn(
                List.of(new SocialBindingService.Option("corp", "Corp", false, true, "oidc")));

        var verifySession = new MockHttpSession();
        SocialBindingController.prepare(service, principal, "corp", verifySession, true);
        var intent = assertInstanceOf(SocialBindingController.Intent.class,
                verifySession.getAttribute(SocialBindingController.INTENT));
        assertTrue(intent.verify());
        assertEquals("corp", intent.key());

        var bindNoRecent = new MockHttpSession();
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> SocialBindingController.prepare(service, principal, "corp", bindNoRecent, false))
                .getStatusCode());

        var bindExpired = new MockHttpSession();
        bindExpired.setAttribute(SocialBindingController.RECENT,
                new SocialBindingController.Intent(90001L, "github", 1L, false));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> SocialBindingController.prepare(service, principal, "corp", bindExpired, false))
                .getStatusCode());
    }
}
