package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.admin.SocialCatalogController;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.security.OAuth2AuthenticationSuccessHandler;
import com.ghostchu.btn.sparkle.security.SocialIdentity;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.SocialBindingService;
import com.ghostchu.btn.sparkle.service.SocialCatalog;
import com.ghostchu.btn.sparkle.service.SocialCatalog.Version;
import com.ghostchu.btn.sparkle.service.SocialDirectory;
import com.ghostchu.btn.sparkle.service.SocialProtocols;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ManagedLoginControllerTest {

    @Test
    void resolvesRequestOriginAcrossDirectAndReverseProxiedRequests() {
        var direct = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        direct.setScheme("https");
        direct.setServerName("btn.example.org");
        direct.setServerPort(443);
        assertEquals("https://btn.example.org", ManagedLoginController.resolveRequestOrigin(direct));
        assertTrue(ManagedLoginController.matchesOriginAndPath(
                direct, "https://btn.example.org", "/auth/callback/microsoft"));

        var proxied = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        proxied.setScheme("http");
        proxied.setServerName("127.0.0.1");
        proxied.setServerPort(7799);
        proxied.addHeader("X-Forwarded-Proto", "https");
        proxied.addHeader("Host", "btn.example.org");
        assertEquals("https://btn.example.org", ManagedLoginController.resolveRequestOrigin(proxied));
        assertTrue(ManagedLoginController.matchesOriginAndPath(
                proxied, "https://btn.example.org", "/auth/callback/microsoft"));

        var multiHeader = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        multiHeader.setScheme("http");
        multiHeader.addHeader("X-Forwarded-Proto", "https, http");
        multiHeader.addHeader("X-Forwarded-Host", "BTN.Example.org:443, internal:7799");
        assertEquals("https://btn.example.org", ManagedLoginController.resolveRequestOrigin(multiHeader));

        var customPort = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        customPort.setScheme("http");
        customPort.addHeader("X-Forwarded-Proto", "https");
        customPort.addHeader("Host", "btn.example.org");
        customPort.addHeader("X-Forwarded-Port", "8443");
        assertEquals("https://btn.example.org:8443", ManagedLoginController.resolveRequestOrigin(customPort));

        var ipv6 = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        ipv6.setScheme("https");
        ipv6.addHeader("Host", "[::1]:8443");
        assertEquals("https://[::1]:8443", ManagedLoginController.resolveRequestOrigin(ipv6));

        var httpOnly = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        httpOnly.setScheme("http");
        httpOnly.addHeader("Host", "btn.example.org");
        assertFalse(ManagedLoginController.matchesOriginAndPath(
                httpOnly, "https://btn.example.org", "/auth/callback/microsoft"));

        var malformed = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        malformed.setScheme("https");
        malformed.addHeader("X-Forwarded-Host", "btn.example.org/evil");
        assertNull(ManagedLoginController.resolveRequestOrigin(malformed));
    }

    @Test
    @SuppressWarnings("unchecked")
    void startAndCallbackVerifyAdminBehindReverseProxy() throws Exception {
        var catalog = mock(SocialCatalog.class);
        var protocols = mock(SocialProtocols.class);
        var directory = mock(SocialDirectory.class);
        var bindings = mock(SocialBindingService.class);
        var clients = mock(ClientRegistrationRepository.class);
        var users = mock(IUserService.class);
        var success = mock(OAuth2AuthenticationSuccessHandler.class);
        var redis = mock(RedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);

        var version = new Version("microsoft", Provider.MICROSOFT, "Microsoft",
                "/auth/callback/microsoft", 1, false, false, true, Map.of("client", "cid"));
        when(catalog.origin()).thenReturn("https://btn.example.org");
        when(catalog.version(eq("microsoft"), anyInt())).thenReturn(version);
        when(clients.findByRegistrationId("microsoft")).thenReturn(null);

        var admin = new User().setId(90001L).setRole("admin");
        when(users.getById(90001L)).thenReturn(admin);

        var storedStates = new java.util.HashMap<String, String>();
        doAnswer(inv -> {
            storedStates.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(values).set(anyString(), anyString(), any(Duration.class));
        when(values.getAndDelete(anyString())).thenAnswer(inv -> storedStates.remove(inv.getArgument(0)));

        when(protocols.redirect(eq(version), anyString(), anyString())).thenAnswer(inv ->
                "https://login.microsoftonline.com/common/oauth2/v2.0/authorize?state=" + inv.getArgument(1));
        when(protocols.exchange(eq(version), anyMap(), anyString(), anyString()))
                .thenReturn(new SocialIdentity("microsoft", "https://login.microsoftonline.com/t/v2.0", "sub-1"));

        var controller = new ManagedLoginController(
                catalog, protocols, directory, bindings, clients, users, success, redis);

        var session = new MockHttpSession();
        session.setAttribute(SocialCatalogController.Test.class.getName(),
                new SocialCatalogController.Test(90001L, "microsoft", 1, Instant.now().getEpochSecond() + 300));

        var startReq = new MockHttpServletRequest("GET", "/login/social/microsoft");
        startReq.setScheme("http");
        startReq.setServerName("127.0.0.1");
        startReq.setServerPort(7799);
        startReq.addHeader("X-Forwarded-Proto", "https");
        startReq.addHeader("X-Forwarded-Host", "btn.example.org");
        startReq.setSession(session);
        var startResp = new MockHttpServletResponse();

        controller.start("microsoft", startReq, startResp);
        String redirectUrl = startResp.getRedirectedUrl();
        assertNotNull(redirectUrl);
        assertTrue(redirectUrl.startsWith("https://login.microsoftonline.com/common/oauth2/v2.0/authorize?state="));
        String state = URI.create(redirectUrl).getQuery().split("=")[1];

        var callbackReq = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        callbackReq.setScheme("http");
        callbackReq.setServerName("127.0.0.1");
        callbackReq.setServerPort(7799);
        callbackReq.addHeader("X-Forwarded-Proto", "https");
        callbackReq.addHeader("Host", "btn.example.org");
        callbackReq.setSession(session);
        var callbackResp = new MockHttpServletResponse();
        var auth = UsernamePasswordAuthenticationToken.authenticated(
                new SparkleUserDetails(admin, null), null, List.of());

        controller.callback(Map.of("state", state, "code", "ms-code"), auth, callbackReq, callbackResp);
        assertEquals("/admin/social-login", callbackResp.getRedirectedUrl());
        verify(catalog).verified(version);

        // Missing session redirects to error
        var noSessionReq = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        var noSessionResp = new MockHttpServletResponse();
        controller.callback(Map.of("state", state, "code", "ms-code"), auth, noSessionReq, noSessionResp);
        assertEquals("/oauth/error?retryable=true", noSessionResp.getRedirectedUrl());
    }

    @Test
    @SuppressWarnings("unchecked")
    void callbackRejectsMismatchedStateAndOrigin() throws Exception {
        var catalog = mock(SocialCatalog.class);
        var protocols = mock(SocialProtocols.class);
        var redis = mock(RedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        var controller = new ManagedLoginController(
                catalog, protocols, mock(SocialDirectory.class), mock(SocialBindingService.class),
                mock(ClientRegistrationRepository.class), mock(IUserService.class),
                mock(OAuth2AuthenticationSuccessHandler.class), redis);

        var session = new MockHttpSession();
        var version = new Version("microsoft", Provider.MICROSOFT, "Microsoft",
                "/auth/callback/microsoft", 1, true, true, true, Map.of("client", "cid"));
        when(catalog.origin()).thenReturn("https://btn.example.org");
        when(catalog.version(eq("microsoft"), anyInt())).thenReturn(version);

        var startReq = new MockHttpServletRequest("GET", "/login/social/microsoft");
        startReq.setScheme("https");
        startReq.setServerName("btn.example.org");
        startReq.setServerPort(443);
        startReq.setSession(session);
        when(protocols.redirect(eq(version), anyString(), anyString())).thenReturn("https://example.org/auth");
        controller.start("microsoft", startReq, new MockHttpServletResponse());

        // Mismatched state
        when(values.getAndDelete(anyString())).thenReturn(null);
        var badStateReq = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        badStateReq.setSession(session);
        var badStateResp = new MockHttpServletResponse();
        controller.callback(Map.of("state", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", "code", "x"),
                null, badStateReq, badStateResp);
        assertEquals("/oauth/error?retryable=true", badStateResp.getRedirectedUrl());

        // Mismatched origin
        var startReq2 = new MockHttpServletRequest("GET", "/login/social/microsoft");
        startReq2.setScheme("https");
        startReq2.setServerName("btn.example.org");
        startReq2.setServerPort(443);
        startReq2.setSession(session);
        var stored = new java.util.HashMap<String, String>();
        doAnswer(inv -> { stored.put(inv.getArgument(0), inv.getArgument(1)); return null; })
                .when(values).set(anyString(), anyString(), any(Duration.class));
        when(values.getAndDelete(anyString())).thenAnswer(inv -> stored.remove(inv.getArgument(0)));
        when(protocols.redirect(eq(version), anyString(), anyString())).thenAnswer(inv ->
                "https://example.org/auth?state=" + inv.getArgument(1));
        var startResp2 = new MockHttpServletResponse();
        controller.start("microsoft", startReq2, startResp2);
        String state = URI.create(startResp2.getRedirectedUrl()).getQuery().split("=")[1];

        var badOriginReq = new MockHttpServletRequest("GET", "/auth/callback/microsoft");
        badOriginReq.setScheme("http");
        badOriginReq.addHeader("Host", "other.example.org");
        badOriginReq.setSession(session);
        var badOriginResp = new MockHttpServletResponse();
        controller.callback(Map.of("state", state, "code", "x"), null, badOriginReq, badOriginResp);
        assertEquals("/oauth/error?retryable=true", badOriginResp.getRedirectedUrl());
    }
}
