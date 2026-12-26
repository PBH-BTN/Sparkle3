package com.ghostchu.btn.sparkle.security;

import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.controller.ui.SocialBindingController;
import com.ghostchu.btn.sparkle.service.SocialBindingService;
import java.time.Instant;
import com.ghostchu.btn.sparkle.service.BlurredAvatarDiskCache;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import com.ghostchu.btn.sparkle.service.points.PointsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * GitHub OAuth2 认证成功处理器
 * 在用户通过 GitHub OAuth 授权后处理用户信息
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OAuth2AuthenticationSuccessHandler implements AuthenticationSuccessHandler {

    private final SocialBindingService bindings;
    private final IUserService userService;
    private final BlurredAvatarDiskCache blurredAvatarDiskCache;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final PointsService pointsService;
    private final UserAccountDeletionService accountDeletionService;
    private final RestClient restClient = RestClient.create();

    @Override
    public void onAuthenticationSuccess(@NotNull HttpServletRequest request,
                                        @NotNull HttpServletResponse response,
                                        @NotNull Authentication authentication) throws IOException {
        try {
            assert authentication.getPrincipal() != null;
            OAuth2User oAuth2User = (OAuth2User) authentication.getPrincipal();
            var token = (OAuth2AuthenticationToken) authentication;
            String key = token.getAuthorizedClientRegistrationId();
            HttpSession session = request.getSession();
            request.setAttribute("sparkle.social.instance", key);
            session.removeAttribute(SocialRegistration.PENDING);
            Object pending = request.getAttribute(SocialBindingController.INTENT);
            if (request.getAttribute(UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE)
                    instanceof UserAccountDeletionService.ReauthenticationIntent intent) {
                if (intent.expiresAtEpochSecond() < Instant.now().getEpochSecond()) throw new IllegalArgumentException();
                session.setAttribute(UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE, intent);
            }
            if (!(pending instanceof SocialBindingController.Intent testing && testing.verify())) {
                bindings.requireEnabled(key);
            }
            SocialIdentity identity = bindings.identify(key, oAuth2User);
            if (deletion(request,response,authentication,identity,pending)) return;

            if (!"github".equals(key) || pending != null) {
                Long bindUser = null;
                boolean verify = false;
                if (!request.getRequestURI().equals("/login/oauth2/code/" + key)) throw new IllegalArgumentException();
                if (pending instanceof SocialBindingController.Intent intent) {
                    if (!intent.key().equals(key) || intent.expiry() < Instant.now().getEpochSecond()
                            || !Long.valueOf(intent.userId()).equals(request.getAttribute("sparkle.social.previous"))) {
                        throw new IllegalArgumentException();
                    }
                    if (request.getAttribute(OAuthOriginFilter.FLOW) instanceof OAuthOriginFilter.Proof proof) {
                        var relay = (OAuthOriginFilter) request.getAttribute(OAuthOriginFilter.PROOF);
                        String target = relay.finishBinding(proof, identity);
                        logoutAndInvalidate(request, response, authentication);
                        response.sendRedirect(target);
                        return;
                    }
                    bindUser = intent.userId();
                    verify = intent.verify();
                }
                if (bindUser != null) request.setAttribute("sparkle.social.instance", "");
                if (bindUser == null && bindings.needsRegistration(identity)) {
                    beginRegistration(request,response,identity,1);
                    return;
                }
                User user = bindings.authenticate(key, oAuth2User, bindUser, verify);
                session.removeAttribute(PendingGithubRegistration.SESSION_ATTRIBUTE);
                var principal = new SparkleUserDetails(user, null);
                saveAuthentication(request, UsernamePasswordAuthenticationToken.authenticated(
                        principal, null, principal.getAuthorities()));
                response.sendRedirect(verify ? "/admin/social-login" : bindUser == null ? "/" : "/user/settings/login-methods");
                return;
            }
            bindings.requireEnabled("github");
            Long githubId = Long.valueOf(SocialIdentity.authenticated(
                    SocialIdentity.Provider.GITHUB, "github", oAuth2User, null).subject());
            String login = oAuth2User.getAttribute("login");
            String email = oAuth2User.getAttribute("email");
            String avatarUrl = oAuth2User.getAttribute("avatar_url");
            String name = oAuth2User.getAttribute("name");

            if (login == null || login.isBlank())
                throw new IllegalArgumentException("GitHub OAuth 登录失败，无法获取用户名");

            // 如果 email 为 null，尝试从 GitHub API 获取
            if (email == null || email.isBlank()) {
                email = fetchPrimaryEmailFromGitHub(authentication);
                if (email == null || email.isBlank()) {
                    throw new IllegalArgumentException("GitHub OAuth 登录失败，无法获取用户邮箱。请在 GitHub 设置中将邮箱设为公开或授予 user:email 权限");
                }
            }

            if (email.endsWith("sparkle.system")) {
                throw new IllegalArgumentException("不允许使用的保留邮件地址");
            }

            if (avatarUrl == null || avatarUrl.isBlank())
                avatarUrl = "https://github.githubassets.com/images/modules/logos_page/GitHub-Mark.png";
            if (name == null || name.isBlank()) name = login;
            if (!userService.isGithubAccountRegistered(githubId.longValue())) {
                HttpSession registrationSession = request.getSession();
                registrationSession.setAttribute(
                        PendingGithubRegistration.SESSION_ATTRIBUTE,
                        new PendingGithubRegistration(
                                githubId.longValue(),
                                login,
                                avatarUrl,
                                name,
                                email
                        )
                );
                saveAuthentication(request, authentication);
                response.sendRedirect(OAuthOriginFilter.successTarget(request, "/register"));
                return;
            }

            User user = userService.userGithubOAuthLogin(authentication, InetAddress.ofLiteral(request.getRemoteAddr()), githubId.longValue(), login, avatarUrl, name, email);
            blurredAvatarDiskCache.refreshOnLogin(user.getId());
            try {
                pointsService.awardDailyLogin(user.getId());
            } catch (Exception exception) {
                log.warn("Unable to award daily login points to user {}: {}",
                        user.getId(), exception.getMessage());
            }

            // 创建 SparkleUserDetails 包装我们的 User 实体
            SparkleUserDetails userDetails = new SparkleUserDetails(user, oAuth2User);

            // 创建新的 Authentication 对象
            UsernamePasswordAuthenticationToken newAuth = new UsernamePasswordAuthenticationToken(
                    userDetails,
                    authentication.getCredentials(),
                    userDetails.getAuthorities()
            );
            newAuth.setDetails(authentication.getDetails());

            saveAuthentication(request, newAuth);

            // 重定向到首页
            response.sendRedirect(OAuthOriginFilter.successTarget(request, "/"));
        } catch (Exception e) {
            log.warn("Social sign-in failed ({})", e.getClass().getSimpleName());
            // 清除 SecurityContext
            SecurityContextHolder.clearContext();
            // 使注销处理器清理会话
            new SecurityContextLogoutHandler().logout(request, response, authentication);
            // 使当前会话失效
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            String message = "Login failed";
            response.sendRedirect("/oauth/error?message="
                    + URLEncoder.encode(message, StandardCharsets.UTF_8)
                    + "&retryable=true");
        }
    }

    public boolean deletion(HttpServletRequest request, HttpServletResponse response, Authentication authentication,
                            SocialIdentity identity, Object pending) throws Exception {
            HttpSession session = request.getSession();
            String key = identity.instance();
            var deletionIntent = accountDeletionService.reauthenticationIntent(session);
            if (deletionIntent != null) {
                session.removeAttribute(UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE);
                if (pending != null || !key.equals(deletionIntent.instance())) throw new IllegalArgumentException();
                User user = userService.getById(deletionIntent.userId());
                accountDeletionService.startAfterReauthentication(user.getId(), identity);
                accountDeletionService.revokeSessions(user.getId().toString());
                logoutAndInvalidate(request, response, authentication);
                response.sendRedirect("/account-deletion?state=started");
                return true;
            }
            Long pendingDeletionUserId = pending == null ? accountDeletionService.pendingUserId(identity) : null;
            if (pendingDeletionUserId != null) {
                boolean cancelled = accountDeletionService.cancelPendingDeletion(
                        pendingDeletionUserId,
                        "LOGIN_ATTEMPT",
                        "检测到冷静期内的账号登录尝试"
                );
                logoutAndInvalidate(request, response, authentication);
                if (cancelled) {
                    response.sendRedirect("/account-deletion?state=cancelled&reason=login");
                } else {
                    boolean finalized = accountDeletionService.finalizeIfDue(
                            pendingDeletionUserId
                    );
                    boolean completed = finalized
                            || "COMPLETED".equals(accountDeletionService
                            .status(pendingDeletionUserId)
                            .state());
                    response.sendRedirect(
                            completed
                                    ? "/account-deletion?state=completed"
                                    : "/account-deletion?state=error"
                    );
                }
                return true;
            }

            return false;
    }

    public void beginRegistration(HttpServletRequest request, HttpServletResponse response,
                                  SocialIdentity identity, int version) throws IOException {
        HttpSession session = request.getSession();
        session.removeAttribute(PendingGithubRegistration.SESSION_ATTRIBUTE);
        session.setAttribute(SocialRegistration.PENDING, new SocialRegistration.Pending(
                identity, version, java.util.UUID.randomUUID().toString(), Instant.now().getEpochSecond() + 900));
        SecurityContextHolder.clearContext();
        session.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        response.sendRedirect("/register?social=1");
    }

    public void signedIn(HttpServletRequest request, User user, String key) {
        request.changeSessionId();
        request.setAttribute("sparkle.social.instance",key);
        var principal = new SparkleUserDetails(user,null);
        saveAuthentication(request,UsernamePasswordAuthenticationToken.authenticated(
                principal,null,principal.getAuthorities()));
        blurredAvatarDiskCache.refreshOnLogin(user.getId());
        try { pointsService.awardDailyLogin(user.getId()); }
        catch (Exception ignored) { log.warn("Unable to award login points for user {}",user.getId()); }
    }

    private void logoutAndInvalidate(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication
    ) {
        SecurityContextHolder.clearContext();
        new SecurityContextLogoutHandler().logout(request, response, authentication);
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    private void saveAuthentication(
            HttpServletRequest request,
            Authentication authentication
    ) {
        if (authentication.getPrincipal() instanceof SparkleUserDetails principal) {
            request.getSession().setAttribute(SocialBindingController.RECENT, new SocialBindingController.Intent(
                    principal.getUserId(), (String) request.getAttribute("sparkle.social.instance"), Instant.now().getEpochSecond() + 300, false));
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        request.getSession().setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                context
        );
    }

    /**
     * 从 GitHub API 获取用户的主要邮箱
     * 当用户的邮箱设置为私有时，需要通过此 API 获取
     */
    @SuppressWarnings("unchecked")
    private String fetchPrimaryEmailFromGitHub(Authentication authentication) {
        try {
            // 获取 OAuth2 授权客户端
            OAuth2AuthorizedClient authorizedClient = authorizedClientService.loadAuthorizedClient(
                    "github",
                    authentication.getName()
            );

            if (authorizedClient == null) {
                log.warn("无法获取 GitHub OAuth2 授权客户端");
                return null;
            }

            String accessToken = authorizedClient.getAccessToken().getTokenValue();

            // 调用 GitHub API 获取邮箱列表
            List<Map<String, Object>> emails = restClient.get()
                    .uri("https://api.github.com/user/emails")
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Accept", "application/vnd.github.v3+json")
                    .retrieve()
                    .body(List.class);

            if (emails != null && !emails.isEmpty()) {
                // 查找主要邮箱 (primary) 且已验证 (verified) 的邮箱
                for (Map<String, Object> emailInfo : emails) {
                    Boolean primary = (Boolean) emailInfo.get("primary");
                    Boolean verified = (Boolean) emailInfo.get("verified");
                    if (Boolean.TRUE.equals(primary) && Boolean.TRUE.equals(verified)) {
                        String email = (String) emailInfo.get("email");
                        return email;
                    }
                }

                // 如果没有主要邮箱，返回第一个已验证的邮箱
                for (Map<String, Object> emailInfo : emails) {
                    Boolean verified = (Boolean) emailInfo.get("verified");
                    if (Boolean.TRUE.equals(verified)) {
                        String email = (String) emailInfo.get("email");
                        return email;
                    }
                }
            }

            log.warn("GitHub API 未返回任何可用邮箱");
            return null;
        } catch (Exception e) {
            log.error("从 GitHub API 获取邮箱失败", e);
            return null;
        }
    }
}
