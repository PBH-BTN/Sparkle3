package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.controller.ui.SocialBindingController;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import java.time.Duration;
import java.util.UUID;

import static com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE;

/** Keep the browser operation attached to the exact authorization request that initiated it. */
final class SocialAuthorizationRequests implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    private static final String PREFIX = "sparkle:social:oauth:";
    private final HttpSessionOAuth2AuthorizationRequestRepository delegate = new HttpSessionOAuth2AuthorizationRequestRepository();
    private final RedisTemplate<String,String> redis;

    SocialAuthorizationRequests(RedisTemplate<String,String> redis) { this.redis = redis; }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return delegate.loadAuthorizationRequest(request);
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest auth, HttpServletRequest request,
                                         HttpServletResponse response) {
        if (auth == null) {
            delegate.saveAuthorizationRequest(null,request,response);
            return;
        }
        var session = request.getSession();
        var link = session.getAttribute(SocialBindingController.INTENT);
        var deletion = session.getAttribute(REAUTH_SESSION_ATTRIBUTE);
        session.removeAttribute(SocialBindingController.INTENT);
        session.removeAttribute(REAUTH_SESSION_ATTRIBUTE);
        String once = UUID.randomUUID().toString();
        redis.opsForValue().set(PREFIX + once, "1", Duration.ofMinutes(10));
        var bound = OAuth2AuthorizationRequest.from(auth).attributes(attrs -> {
            attrs.put(PREFIX,once);
            if (link != null) attrs.put(SocialBindingController.INTENT,link);
            if (deletion != null) attrs.put(REAUTH_SESSION_ATTRIBUTE,deletion);
        }).build();
        delegate.saveAuthorizationRequest(bound, request, response);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request, HttpServletResponse response) {
        var auth = delegate.removeAuthorizationRequest(request,response);
        if (auth == null) return null;
        String once = auth.getAttribute(PREFIX);
        if (once == null || !"1".equals(redis.opsForValue().getAndDelete(PREFIX + once))) return null;
        var session = request.getSession();
        if (session.getAttribute(SocialBindingController.INTENT) != null
                || session.getAttribute(REAUTH_SESSION_ATTRIBUTE) != null) return null;
        if (request.getParameter("error") == null) {
            request.setAttribute(SocialBindingController.INTENT, auth.getAttribute(SocialBindingController.INTENT));
            request.setAttribute(REAUTH_SESSION_ATTRIBUTE, auth.getAttribute(REAUTH_SESSION_ATTRIBUTE));
        }
        return auth;
    }
}
