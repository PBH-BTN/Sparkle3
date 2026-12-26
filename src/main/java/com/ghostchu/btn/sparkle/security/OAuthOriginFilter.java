package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.controller.ui.SocialBindingController.Intent;
import com.ghostchu.btn.sparkle.service.SessionImpersonationService;
import com.ghostchu.btn.sparkle.service.SocialBindingService;
import org.springframework.security.core.context.SecurityContext;
import java.time.Instant;

import static com.ghostchu.btn.sparkle.controller.ui.SocialBindingController.INTENT;
import static com.ghostchu.btn.sparkle.controller.ui.SocialBindingController.RECENT;
import static com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;

/** Browser-bound, one-use handoff between origins sharing this application. */
public class OAuthOriginFilter extends OncePerRequestFilter {
    static final String PROOF = OAuthOriginFilter.class.getName() + ".binding";
    private final SocialBindingService bindings;
    static final String FLOW = OAuthOriginFilter.class.getName();
    private static final String PREFIX = "sparkle:oauth-origin:";
    private final RedisTemplate<String, String> redis;
    private final ClientRegistrationRepository clients;
    private final org.springframework.core.env.Environment environment;
    private final FindByIndexNameSessionRepository<? extends Session> sessions;

    public OAuthOriginFilter(@Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
                             ClientRegistrationRepository clients, org.springframework.core.env.Environment environment,
                             FindByIndexNameSessionRepository<? extends Session> sessions, SocialBindingService bindings) {
        this.bindings = bindings;
        this.redis = redis;
        this.environment = environment;
        this.clients = clients;
        this.sessions = sessions;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (path.startsWith("/login/oauth2/code/")) {
            request.setAttribute(PROOF, this);
            var current = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            if (current != null && current.getPrincipal() instanceof SparkleUserDetails details) {
                request.setAttribute("sparkle.social.previous", details.getUserId());
            }
        }
        String configuredCallback = clients.findByRegistrationId("github").getRedirectUri();
        if (!environment.getProperty("sparkle.web.allow-alternate-domains", Boolean.class, true)
                && !path.startsWith("/api/") && !path.startsWith("/ping/")
                && !configuredCallback.contains("{")) {
            String primary = URI.create(configuredCallback).resolve("/").toString();
            String current = URI.create(request.getRequestURL().toString()).resolve("/").toString();
            if (!primary.equals(current)) {
                response.sendRedirect(primary);
                return;
            }
        }
        if (!path.startsWith("/oauth2/")) {
            chain.doFilter(request, response);
            return;
        }
        response.setHeader("Referrer-Policy", "no-referrer");
        String origin = URI.create(request.getRequestURL().toString()).resolve("/").toString();
        String callback = clients.findByRegistrationId("github").getRedirectUri();
        if (path.equals("/oauth2/authorization/github") && !callback.contains("{")) {
            String canonical = URI.create(callback).resolve("/").toString();
            if (!origin.equals(canonical)) {
                String nonce = UUID.randomUUID().toString();
                request.getSession().setAttribute(FLOW, nonce);
                String ticket = issue((request.getSession().getAttribute(INTENT) == null ? "login:" : "start:") + origin + "\n" + nonce + "\n" + request.getSession().getId());
                response.sendRedirect(canonical + "oauth2/relay/start?ticket=" + ticket);
                return;
            }
        }
        if (path.equals("/oauth2/relay/start")) {
            String value = consume(request);
            if (value == null || !(value.startsWith("start:") || value.startsWith("login:"))) { response.sendError(400); return; }
            boolean linking = value.startsWith("start:");
            value = value.substring(6);
            String[] start = value.split("\\n", 3);
            Session initiating = start.length == 3 ? sessions.findById(start[2]) : null;
            if (initiating == null) { response.sendError(400); return; }
            var canonical = request.getSession();
            Intent link;
            try { link = binding(initiating, start[1]); }
            catch (IllegalArgumentException invalid) { response.sendError(400); return; }
            Object deletion = initiating.getAttribute(REAUTH_SESSION_ATTRIBUTE);
            if (linking != (link != null) || link != null && deletion != null) { response.sendError(400); return; }
            canonical.setAttribute(REAUTH_SESSION_ATTRIBUTE, deletion);
            canonical.setAttribute(INTENT, link);
            canonical.setAttribute(PROOF, link == null ? null : new Proof(start[0], start[1], link));
            canonical.setAttribute(FLOW, linking ? null : start[0] + "\n" + start[1]);
            response.sendRedirect("/oauth2/authorization/github");
            return;
        }
        if (path.equals("/oauth2/relay/export")) {
            HttpSession session = request.getSession(false);
            String value = session == null ? null : (String) session.getAttribute(FLOW);
            if (value == null || !value.contains("\n")) { response.sendError(400); return; }
            session.removeAttribute(FLOW);
            String[] parts = value.split("\n", 2);
            String ticket = issue(parts[1] + "\n" + session.getId());
            response.sendRedirect(parts[0] + "oauth2/relay/finish?ticket=" + ticket);
            return;
        }
        if (path.equals("/oauth2/relay/finish")) {
            String value = consume(request);
            HttpSession local = request.getSession(false);
            if (value == null || local == null) { response.sendError(400); return; }
            String[] parts = value.split("\n", 2);
            if (parts.length != 2 || !parts[0].equals(local.getAttribute(FLOW))) {
                response.sendError(400); return;
            }
            if (parts[1].startsWith("bind:")) {
                var fields = parts[1].split(":", 4);
                Object pending = local.getAttribute(INTENT);
                local.removeAttribute(FLOW);
                local.removeAttribute(INTENT);
                if (!(pending instanceof Intent link) || !matches(link, local.getAttribute(SPRING_SECURITY_CONTEXT_KEY))
                        || !link.key().equals("github") || link.verify() || fields.length != 4
                        || !fields[1].equals(Long.toString(link.userId())) || !fields[2].equals(Long.toString(link.expiry()))
                        || local.getAttribute(SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null
                        || local.getAttribute(REAUTH_SESSION_ATTRIBUTE) != null) {
                    response.sendError(400); return;
                }
                try {
                    bindings.managed(new SocialIdentity("github", null, fields[3]), 1, link.userId());
                    response.sendRedirect("/user/settings/login-methods");
                } catch (RuntimeException rejected) {
                    response.sendRedirect("/oauth/error?retryable=true");
                }
                return;
            }
            if (local.getAttribute(INTENT) != null) { response.sendError(400); return; }
            Session source = sessions.findById(parts[1]);
            if (source == null) { response.sendError(400); return; }
            local.removeAttribute(FLOW);
            request.changeSessionId();
            transferLogin(source, local);
            response.sendRedirect(source.getAttribute(PendingGithubRegistration.SESSION_ATTRIBUTE) == null
                    ? "/" : "/register");
            return;
        }
        chain.doFilter(request, response);
    }

    record Proof(String origin, String nonce, Intent intent) implements java.io.Serializable {}

    static Intent binding(Session source, String nonce) {
        if (!nonce.equals(source.getAttribute(FLOW))) throw new IllegalArgumentException();
        Intent intent = source.getAttribute(INTENT);
        if (intent != null && (!matches(intent, source.getAttribute(SPRING_SECURITY_CONTEXT_KEY))
                || source.getAttribute(SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null
                || intent.verify() || !"github".equals(intent.key()))) throw new IllegalArgumentException();
        return intent;
    }

    private static boolean matches(Intent intent, Object context) {
        return intent != null && intent.expiry() > Instant.now().getEpochSecond()
                && context instanceof SecurityContext security && security.getAuthentication() != null
                && security.getAuthentication().isAuthenticated()
                && security.getAuthentication().getPrincipal() instanceof SparkleUserDetails user
                && user.getUserId() == intent.userId();
    }

    static void transferLogin(Session source, HttpSession local) {
        Object context = source.getAttribute(SPRING_SECURITY_CONTEXT_KEY);
        Object registration = source.getAttribute(PendingGithubRegistration.SESSION_ATTRIBUTE);
        Intent recent = source.getAttribute(RECENT);
        local.setAttribute(SPRING_SECURITY_CONTEXT_KEY, context);
        local.setAttribute(PendingGithubRegistration.SESSION_ATTRIBUTE, registration);
        local.setAttribute(RECENT, registration == null && matches(recent, context) ? recent : null);
    }

    // Only the browser holding the initiating session may commit the binding.
    String finishBinding(Proof proof, SocialIdentity identity) {
        String ticket = issue(proof.nonce() + "\nbind:" + proof.intent().userId() + ":"
                + proof.intent().expiry() + ":" + identity.subject());
        return proof.origin() + "oauth2/relay/finish?ticket=" + ticket;
    }

    public static String successTarget(HttpServletRequest request, String fallback) {
        Object flow = request.getSession().getAttribute(FLOW);
        return flow instanceof String value && value.contains("\n") ? "/oauth2/relay/export" : fallback;
    }

    private String issue(String value) {
        String ticket = UUID.randomUUID().toString();
        redis.opsForValue().set(PREFIX + ticket, value, Duration.ofMinutes(2));
        return ticket;
    }

    private String consume(HttpServletRequest request) {
        String ticket = request.getParameter("ticket");
        if (ticket == null || !ticket.matches("[a-f0-9-]{36}")) return null;
        return redis.opsForValue().getAndDelete(PREFIX + ticket);
    }
}
