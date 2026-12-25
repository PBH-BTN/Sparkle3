package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.ImpersonationView;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class SessionImpersonationService {
    public static final String ORIGINAL_USER_ID_ATTR = "sparkle.impersonation.original_user_id";
    public static final String ORIGINAL_AUTH_ATTR = "sparkle.impersonation.original_authentication";

    private final IUserService userService;

    public void start(
            long targetUserId,
            @Nullable SparkleUserDetails currentPrincipal,
            HttpServletRequest request
    ) throws BusinessException {
        if (currentPrincipal == null || currentPrincipal.getUserId() == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "Browser login session required");
        }
        if (session.getAttribute(ORIGINAL_USER_ID_ATTR) != null) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "Already switched to another account; switch back first"
            );
        }

        User actor = userService.getById(currentPrincipal.getUserId());
        if (actor == null || actor.isSuspended() || !AdminPolicy.isAdmin(actor)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Administrator access required");
        }
        if (targetUserId == actor.getId()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Cannot switch to your own account");
        }

        User target = userService.getById(targetUserId);
        if (target == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Target user not found");
        }

        Authentication originalAuth = SecurityContextHolder.getContext().getAuthentication();
        session.setAttribute(ORIGINAL_USER_ID_ATTR, actor.getId());
        session.setAttribute(ORIGINAL_AUTH_ATTR, originalAuth);

        SparkleUserDetails targetDetails = new SparkleUserDetails(target, null);
        Authentication impersonatedAuth = UsernamePasswordAuthenticationToken.authenticated(
                targetDetails,
                null,
                targetDetails.getAuthorities()
        );
        saveAuthentication(session, impersonatedAuth);
        log.info("Administrator {} started impersonating user {}", actor.getId(), target.getId());
    }

    public void stop(HttpServletRequest request) throws BusinessException {
        HttpSession session = request.getSession(false);
        if (session == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Not currently switched to another account");
        }
        Long originalUserId = readOriginalUserId(session);
        if (originalUserId == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Not currently switched to another account");
        }

        Long impersonatedUserId = currentPrincipalUserId();
        Authentication originalAuth = session.getAttribute(ORIGINAL_AUTH_ATTR) instanceof Authentication auth
                ? auth
                : null;
        OAuth2User originalOAuth2User = originalAuth != null
                && originalAuth.getPrincipal() instanceof SparkleUserDetails details
                ? details.getOauth2User()
                : null;

        User originalUser = userService.getById(originalUserId);
        if (originalUser == null || originalUser.isSuspended()) {
            session.invalidate();
            SecurityContextHolder.clearContext();
            throw new BusinessException(HttpStatus.FORBIDDEN, "Original account is no longer available");
        }

        SparkleUserDetails restoredDetails = new SparkleUserDetails(originalUser, originalOAuth2User);
        Authentication restoredAuth = UsernamePasswordAuthenticationToken.authenticated(
                restoredDetails,
                null,
                restoredDetails.getAuthorities()
        );
        session.removeAttribute(ORIGINAL_USER_ID_ATTR);
        session.removeAttribute(ORIGINAL_AUTH_ATTR);
        saveAuthentication(session, restoredAuth);
        log.info("Administrator {} stopped impersonating user {}", originalUser.getId(), impersonatedUserId);
    }

    public @Nullable ImpersonationView current(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        Long originalUserId = readOriginalUserId(session);
        if (originalUserId == null) {
            return null;
        }
        User originalUser = userService.getById(originalUserId);
        return new ImpersonationView(
                true,
                String.valueOf(originalUserId),
                originalUser == null ? null : originalUser.getNickname()
        );
    }

    public boolean isImpersonating(HttpServletRequest request) {
        return readOriginalUserId(request.getSession(false)) != null;
    }

    private void saveAuthentication(HttpSession session, Authentication authentication) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
    }

    private @Nullable Long readOriginalUserId(@Nullable HttpSession session) {
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute(ORIGINAL_USER_ID_ATTR);
        if (value instanceof Long id) {
            return id;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    private @Nullable Long currentPrincipalUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SparkleUserDetails details) {
            return details.getUserId();
        }
        return null;
    }
}
