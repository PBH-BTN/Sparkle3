package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.service.UserApiTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Transient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.regex.Pattern;

final class UserApiTokenAuthenticationFilter extends OncePerRequestFilter {
    private static final String AUTHENTICATED = UserApiTokenAuthenticationFilter.class.getName() + ".AUTHENTICATED";
    private static final Pattern BEARER_SCHEME = Pattern.compile("(?i)^Bearer(?:\\s|,|$)");
    private static final Pattern BEARER = Pattern.compile("(?i:Bearer) +([^\\s,]+)");
    private static final PathPatternRequestMatcher.Builder PATHS = PathPatternRequestMatcher.withDefaults();
    private static final RequestMatcher API = new OrRequestMatcher(
            PATHS.matcher("/api/**"), PATHS.matcher("/debug/**"), PATHS.matcher("/user/avatar/{uid}"),
            PATHS.matcher("/announce"), PATHS.matcher("/tracker/announce"));
    private static final RequestMatcher INTEGRATIONS = PATHS.matcher("/api/integrations/**");
    private static final RequestMatcher SESSION_OPERATIONS = new OrRequestMatcher(
            PATHS.matcher("/api/ui/login-bindings/**"), PATHS.matcher("/api/admin/social-login/**"),
            PATHS.matcher("/api/ui/social-registration/**"), PATHS.matcher("/api/ui/registration"), PATHS.matcher("/api/ui/logout"),
            PATHS.matcher("/api/admin/impersonation/**"), PATHS.matcher("/api/ui/impersonation/**"));

    private final UserApiTokenService tokens;

    UserApiTokenAuthenticationFilter(UserApiTokenService tokens) {
        this.tokens = tokens;
    }

    static boolean authenticatedWithToken(HttpServletRequest request) {
        return Boolean.TRUE.equals(request.getAttribute(AUTHENTICATED));
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !API.matches(request) || INTEGRATIONS.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
        if (headers.stream().noneMatch(header -> BEARER_SCHEME.matcher(header.stripLeading()).find())) {
            chain.doFilter(request, response);
            return;
        }
        if (SESSION_OPERATIONS.matches(request)) {
            SecurityConfig.writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED, "GitHub login session required");
            return;
        }

        var credentials = BEARER.matcher(headers.getFirst());
        var principal = headers.size() == 1 && credentials.matches()
                ? tokens.authenticate(credentials.group(1)).orElse(null)
                : null;
        if (principal == null) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"");
            SecurityConfig.writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED, "Invalid API token");
            return;
        }

        // Keep bearer identity request-local. In particular, it must never overwrite a browser session.
        var previous = SecurityContextHolder.getDeferredContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new ApiTokenAuthentication(principal));
        SecurityContextHolder.setContext(context);
        request.setAttribute(AUTHENTICATED, true);
        try {
            chain.doFilter(request, response);
        } finally {
            request.removeAttribute(AUTHENTICATED);
            SecurityContextHolder.setDeferredContext(previous);
        }
    }

    // SessionManagementFilter may try to save a newly authenticated context. Spring Security
    // recognizes transient authentications and omits them from its HTTP session repository.
    @Transient
    private static final class ApiTokenAuthentication extends UsernamePasswordAuthenticationToken {
        private ApiTokenAuthentication(SparkleUserDetails principal) {
            super(principal, null, principal.getAuthorities());
        }
    }
}
