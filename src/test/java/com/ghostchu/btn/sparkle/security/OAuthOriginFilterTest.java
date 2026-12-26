package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.controller.ui.SocialBindingController;
import com.ghostchu.btn.sparkle.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.session.MapSession;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OAuthOriginFilterTest {
    @Test
    void preservesLocalLoginAndRelaysOnlyServerSideFlow() {
        var request = new MockHttpServletRequest();
        assertEquals("/register", OAuthOriginFilter.successTarget(request, "/register"));
        request.getSession().setAttribute(OAuthOriginFilter.class.getName(), "https://example.org/\nnonce");
        assertEquals("/oauth2/relay/export", OAuthOriginFilter.successTarget(request, "/"));
    }
    @Test
    void missingTicketIsRejected() throws Exception {
        var clients = org.mockito.Mockito.mock(org.springframework.security.oauth2.client.registration.ClientRegistrationRepository.class);
        var client = org.springframework.security.oauth2.client.registration.ClientRegistration.withRegistrationId("github")
                .clientId("test").authorizationGrantType(org.springframework.security.oauth2.core.AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("https://primary.example/login/oauth2/code/github")
                .authorizationUri("https://github.com/login/oauth/authorize").tokenUri("https://github.com/login/oauth/access_token")
                .build();
        org.mockito.Mockito.when(clients.findByRegistrationId("github")).thenReturn(client);
        var filter = new OAuthOriginFilter(null, clients, new org.springframework.mock.env.MockEnvironment(), null, null);
        var request = new MockHttpServletRequest("GET", "/oauth2/relay/finish");
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        filter.doFilter(request, response, new org.springframework.mock.web.MockFilterChain());
        assertEquals(400, response.getStatus());
    }

    @Test
    void relayRequiresMatchingOwnerAndFreshMarker() {
        var source = new MapSession();
        var local = new MockHttpSession();
        var principal = new SparkleUserDetails(new User().setId(42L), null);
        var context = new SecurityContextImpl(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, java.util.List.of()));
        source.setAttribute("SPRING_SECURITY_CONTEXT", context);
        var recent = new SocialBindingController.Intent(42L, "github", Long.MAX_VALUE, false);
        var other = new SocialBindingController.Intent(43L, "github", Long.MAX_VALUE, false);
        var expired = new SocialBindingController.Intent(42L, "github", 1, false);
        for (var marker : new Object[]{recent, other, expired, null}) {
            local.setAttribute(SocialBindingController.RECENT, other);
            source.setAttribute(SocialBindingController.RECENT, marker);
            OAuthOriginFilter.transferLogin(source, local);
            assertEquals(marker == recent ? recent : null, local.getAttribute(SocialBindingController.RECENT));
        }
        source.setAttribute(SocialBindingController.INTENT, recent);
        source.setAttribute(OAuthOriginFilter.FLOW, "nonce");
        assertEquals(recent, OAuthOriginFilter.binding(source, "nonce"));
        assertThrows(IllegalArgumentException.class, () -> OAuthOriginFilter.binding(source, "wrong"));
        for (var intent : java.util.List.of(other, expired)) {
            source.setAttribute(SocialBindingController.INTENT, intent);
            assertThrows(IllegalArgumentException.class, () -> OAuthOriginFilter.binding(source, "nonce"));
        }
        source.removeAttribute(SocialBindingController.INTENT);
        assertNull(OAuthOriginFilter.binding(source, "nonce"));
    }
}
