package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.controller.ui.SocialBindingController;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SocialAuthorizationRequestsTest {
    @Test
    @SuppressWarnings("unchecked")
    void relayProofFollowsAuthorizationAndSuppliesTheInitiatingOwner() {
        RedisTemplate<String,String> redis = mock();
        ValueOperations<String,String> ops = mock();
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.getAndDelete(anyString())).thenReturn("1");
        var repository = new SocialAuthorizationRequests(redis);
        var start = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var intent = new SocialBindingController.Intent(42, "github", Long.MAX_VALUE, false);
        var proof = new OAuthOriginFilter.Proof("https://alternate.example/", "nonce", intent);
        start.getSession().setAttribute(SocialBindingController.INTENT, intent);
        start.getSession().setAttribute(OAuthOriginFilter.PROOF, proof);
        var auth = OAuth2AuthorizationRequest.authorizationCode().state("correct")
                .clientId("github").authorizationUri("https://github.com/login/oauth/authorize").build();
        repository.saveAuthorizationRequest(auth, start, response);
        assertNull(start.getSession().getAttribute(OAuthOriginFilter.PROOF));
        var callback = new MockHttpServletRequest();
        callback.setSession(start.getSession());
        callback.setParameter("state", "correct");
        assertNotNull(repository.removeAuthorizationRequest(callback, response));
        assertEquals(42L, callback.getAttribute("sparkle.social.previous"));
        assertEquals(proof, callback.getAttribute(OAuthOriginFilter.FLOW));
        assertEquals(intent, callback.getAttribute(SocialBindingController.INTENT));
    }

    @Test
    @SuppressWarnings("unchecked")
    void callbackConsumesOnlyItsOwnPurposeOnce() {
        RedisTemplate<String,String> redis = mock();
        ValueOperations<String,String> ops = mock();
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.getAndDelete(anyString())).thenReturn("1", (String)null);
        var repository = new SocialAuthorizationRequests(redis);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var intent = new SocialBindingController.Intent(42, "one", 100, false);
        request.getSession().setAttribute(SocialBindingController.INTENT, intent);
        var auth = OAuth2AuthorizationRequest.authorizationCode().state("correct")
                .clientId("one").authorizationUri("https://auth.example.test/login").build();
        repository.saveAuthorizationRequest(auth, request, response);
        assertNull(request.getSession().getAttribute(SocialBindingController.INTENT));
        request.setParameter("state","wrong");
        assertNull(repository.removeAuthorizationRequest(request,response));
        request.setParameter("state","correct");
        assertNotNull(repository.removeAuthorizationRequest(request,response));
        assertSame(intent,request.getAttribute(SocialBindingController.INTENT));
        assertNull(repository.removeAuthorizationRequest(request,response));
    }
}
