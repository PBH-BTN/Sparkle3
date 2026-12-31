package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.SocialCatalogController.Test;
import com.ghostchu.btn.sparkle.security.*;
import com.ghostchu.btn.sparkle.security.SocialIdentity.Provider;
import com.ghostchu.btn.sparkle.service.*;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static com.ghostchu.btn.sparkle.service.SocialCatalog.invalid;
import static com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE;

@RestController
@Slf4j
public class ManagedLoginController {
    private static final String FLOW = "sparkle:social:flow:";
    private final SocialCatalog catalog;
    private final SocialProtocols protocols;
    private final SocialDirectory directory;
    private final SocialBindingService bindings;
    private final ClientRegistrationRepository clients;
    private final IUserService users;
    private final OAuth2AuthenticationSuccessHandler success;
    private final RedisTemplate<String,String> redis;
    private final SecureRandom random = new SecureRandom();

    public ManagedLoginController(SocialCatalog catalog, SocialProtocols protocols, SocialDirectory directory,
            SocialBindingService bindings, ClientRegistrationRepository clients, IUserService users,
            OAuth2AuthenticationSuccessHandler success, @Qualifier("stringStringRedisTemplate") RedisTemplate<String,String> redis) {
        this.catalog = catalog;
        this.protocols = protocols;
        this.directory = directory;
        this.bindings = bindings;
        this.clients = clients;
        this.users = users;
        this.success = success;
        this.redis = redis;
    }

    private record Flow(String key, int version, String verifier, Test test, SocialBindingController.Intent link,
                        UserAccountDeletionService.ReauthenticationIntent deletion) implements java.io.Serializable {}

    private String random() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String firstHeaderToken(String value) {
        if (value == null || value.isBlank()) return null;
        int comma = value.indexOf(',');
        String first = (comma >= 0 ? value.substring(0, comma) : value).strip();
        return first.isEmpty() ? null : first;
    }

    private static Integer parsePort(String raw) {
        if (raw == null || !raw.matches("[0-9]{1,5}")) return null;
        int port = Integer.parseInt(raw);
        return port >= 1 && port <= 65535 ? port : null;
    }

    static String resolveRequestOrigin(HttpServletRequest request) {
        String rawScheme = firstHeaderToken(request.getHeader("X-Forwarded-Proto"));
        if (rawScheme == null) rawScheme = request.getScheme();
        if (rawScheme == null) return null;
        String scheme = rawScheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) return null;

        String rawHost = firstHeaderToken(request.getHeader("X-Forwarded-Host"));
        if (rawHost == null) rawHost = firstHeaderToken(request.getHeader("Host"));
        String host;
        int port = -1;
        if (rawHost != null) {
            if (rawHost.chars().anyMatch(ch -> ch <= 32 || ch == '/' || ch == '\\' || ch == '@' || ch == '?' || ch == '#')) {
                return null;
            }
            if (rawHost.startsWith("[")) {
                int close = rawHost.indexOf(']');
                if (close < 2) return null;
                host = rawHost.substring(0, close + 1).toLowerCase(Locale.ROOT);
                if (close + 1 < rawHost.length()) {
                    if (rawHost.charAt(close + 1) != ':') return null;
                    Integer parsed = parsePort(rawHost.substring(close + 2));
                    if (parsed == null) return null;
                    port = parsed;
                }
            } else {
                int colon = rawHost.indexOf(':');
                if (colon >= 0) {
                    if (rawHost.indexOf(':', colon + 1) >= 0) return null;
                    host = rawHost.substring(0, colon).toLowerCase(Locale.ROOT);
                    Integer parsed = parsePort(rawHost.substring(colon + 1));
                    if (parsed == null) return null;
                    port = parsed;
                } else {
                    host = rawHost.toLowerCase(Locale.ROOT);
                }
            }
            if (host.isEmpty()) return null;
            if (port == -1) {
                String forwardedPort = firstHeaderToken(request.getHeader("X-Forwarded-Port"));
                if (forwardedPort != null) {
                    Integer parsed = parsePort(forwardedPort);
                    if (parsed == null) return null;
                    port = parsed;
                }
            }
        } else {
            String serverName = request.getServerName();
            if (serverName == null || serverName.isBlank()) return null;
            host = serverName.toLowerCase(Locale.ROOT);
            int serverPort = request.getServerPort();
            if (serverPort >= 1 && serverPort <= 65535) port = serverPort;
        }
        boolean defaultPort = port == -1 || ("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80);
        return scheme + "://" + host + (defaultPort ? "" : ":" + port);
    }

    static boolean matchesOriginAndPath(HttpServletRequest request, String expectedOrigin, String expectedPath) {
        return expectedOrigin.equals(resolveRequestOrigin(request)) && expectedPath.equals(request.getRequestURI());
    }

    @GetMapping("/login/social/{key}")
    @Operation(summary = "Begin a sign-in, linking, verification or reauthorization flow")
    public void start(@PathVariable String key, HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            if (!key.matches("[a-z][a-z0-9_-]{0,63}")) throw invalid();
            if (clients.findByRegistrationId(key) != null) {
                response.sendRedirect("/oauth2/authorization/" + key);
                return;
            }
            var session = request.getSession();
            if (session.getAttribute(SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null) throw invalid();
            Test test = (Test) session.getAttribute(Test.class.getName());
            var link = (SocialBindingController.Intent) session.getAttribute(SocialBindingController.INTENT);
            var deletion = (UserAccountDeletionService.ReauthenticationIntent) session.getAttribute(REAUTH_SESSION_ATTRIBUTE);
            if (test != null && (!key.equals(test.key()) || link != null || deletion != null)
                    || link != null && (!key.equals(link.key()) || deletion != null || link.verify())
                    || deletion != null && !key.equals(deletion.instance())) throw invalid();
            var version = catalog.version(key,test == null ? 0 : test.version());
            if (test == null) bindings.requireEnabled(key);
            String expectedOrigin = catalog.origin();
            if (!matchesOriginAndPath(request, expectedOrigin, request.getRequestURI())) {
                log.warn("Managed login start origin mismatch for provider {} (resolved={}, expected={})",
                        key, resolveRequestOrigin(request), expectedOrigin);
                throw invalid();
            }
            String state = random();
            var flow = new Flow(key,version.version(),random(),test,link,deletion);
            session.removeAttribute(Test.class.getName());
            session.removeAttribute(SocialBindingController.INTENT);
            session.removeAttribute(REAUTH_SESSION_ATTRIBUTE);
            session.setAttribute(FLOW,flow);
            redis.opsForValue().set(FLOW + state,flow.verifier(),Duration.ofMinutes(5));
            response.setHeader("Referrer-Policy","no-referrer");
            response.sendRedirect(version.type() == Provider.LDAP ? "/login?directory=" + state
                    : protocols.redirect(version,state,flow.verifier()));
        } catch (Exception failure) { fail(response,failure); }
    }

    @GetMapping("/auth/callback/{slug}")
    @Operation(summary = "Consume a browser-bound authorization response once")
    public void callback(@RequestParam Map<String,String> params, Authentication authentication,
                         HttpServletRequest request, HttpServletResponse response) throws IOException {
        complete(params,authentication,request,response,false);
    }

    public record Destination(String url) {}

    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.IGNORE, target = Target.USER)
    @PostMapping("/login/directory")
    @Operation(summary = "Authenticate against the directory selected in the pending browser flow")

    public Destination ldap(@RequestBody Map<String,String> params, Authentication authentication,
                     HttpServletRequest request, HttpServletResponse response) throws IOException {
        var redirect = new HttpServletResponseWrapper(response) {
            private String target;
            @Override public void sendRedirect(String url) { target = url; }
        };
        complete(params,authentication,request,redirect,true);
        return new Destination(redirect.target);
    }

    private void complete(Map<String,String> params, Authentication authentication,
                          HttpServletRequest request, HttpServletResponse response, boolean ldap) throws IOException {
        try {
            HttpSession session = request.getSession(false);
            String state = params.get("state");
            if (session == null || !(session.getAttribute(FLOW) instanceof Flow flow)) {
                log.warn("Managed login callback missing session or pending flow (path={})", request.getRequestURI());
                throw invalid();
            }
            if (state == null || !state.matches("[A-Za-z0-9_-]{43}")
                    || !flow.verifier().equals(redis.opsForValue().getAndDelete(FLOW + state))) {
                log.warn("Managed login callback state mismatch for provider {}", flow.key());
                throw invalid();
            }
            if (session.getAttribute(SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null
                    || session.getAttribute(REAUTH_SESSION_ATTRIBUTE) != null
                    || session.getAttribute(SocialBindingController.INTENT) != null) {
                log.warn("Managed login callback rejected due to conflicting session state for provider {}", flow.key());
                throw invalid();
            }
            session.removeAttribute(FLOW);
            var version = catalog.version(flow.key(),flow.version());
            String expectedPath = ldap ? "/login/directory" : version.callback();
            if (ldap != (version.type() == Provider.LDAP)) {
                log.warn("Managed login callback protocol mismatch for provider {}", flow.key());
                throw invalid();
            }
            String expectedOrigin = catalog.origin();
            if (!matchesOriginAndPath(request, expectedOrigin, expectedPath)) {
                log.warn("Managed login callback origin/path mismatch for provider {} (resolved={}, expected={}, path={}, expectedPath={})",
                        flow.key(), resolveRequestOrigin(request), expectedOrigin, request.getRequestURI(), expectedPath);
                throw invalid();
            }
            if (ldap) {
                String bucket = FLOW + "limit:" + UUID.nameUUIDFromBytes(request.getRemoteAddr().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                Long count = redis.opsForValue().increment(bucket);
                if (count == null || count > 15) throw invalid();
                if (count == 1) redis.expire(bucket,Duration.ofMinutes(1));
            }
            var identity = ldap ? directory.authenticate(version,params.get("username"),params.get("password"))
                    : protocols.exchange(version,params,state,flow.verifier());
            long now = Instant.now().getEpochSecond();
            Long current = authentication != null && authentication.getPrincipal() instanceof SparkleUserDetails details
                    ? details.getUserId() : null;
            if (flow.test() != null) {
                if (flow.test().deadline() < now) {
                    log.warn("Managed login verification expired for provider {}", flow.key());
                    throw invalid();
                }
                if (!Objects.equals(current,flow.test().uid()) || !AdminPolicy.isAdmin(users.getById(current))) {
                    log.warn("Managed login verification user/role mismatch for provider {}", flow.key());
                    throw invalid();
                }
                catalog.verified(version);
                response.sendRedirect("/admin/social-login");
                return;
            }
            if (!version.active()) {
                log.warn("Managed login version {} is not active for provider {}", flow.version(), flow.key());
                throw invalid();
            }
            bindings.requireEnabled(flow.key());
            Long owner = null;
            if (flow.link() != null) {
                if (flow.link().expiry() < now || !Objects.equals(current,flow.link().userId())) {
                    log.warn("Managed login link intent expired or user mismatch for provider {}", flow.key());
                    throw invalid();
                }
                owner = current;
            }
            if (flow.deletion() != null) {
                if (flow.deletion().expiresAtEpochSecond() < now) {
                    log.warn("Managed login deletion reauth expired for provider {}", flow.key());
                    throw invalid();
                }
                session.setAttribute(REAUTH_SESSION_ATTRIBUTE,flow.deletion());
            }
            if (success.deletion(request,response,authentication,identity,flow.link())) return;
            if (owner == null && bindings.needsRegistration(identity)) {
                success.beginRegistration(request,response,identity,version.version());
                return;
            }
            var user = bindings.managed(identity,version.version(),owner);
            success.signedIn(request,user,owner == null ? flow.key() : "");
            response.sendRedirect(owner == null ? "/" : "/user/settings/login-methods");
        } catch (Exception failure) { fail(response,failure); }
    }

    private void fail(HttpServletResponse response, Exception failure) throws IOException {
        log.warn("Managed identity flow failed ({})", failure.getClass().getSimpleName());
        if (!response.isCommitted()) response.sendRedirect("/oauth/error?retryable=true");
    }
}
