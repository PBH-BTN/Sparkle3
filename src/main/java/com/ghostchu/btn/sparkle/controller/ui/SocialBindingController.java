package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.SessionImpersonationService;
import com.ghostchu.btn.sparkle.service.SocialBindingService;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/ui/login-bindings")
public class SocialBindingController {
    public static final String INTENT = "sparkle.social.binding";
    public static final String RECENT = "sparkle.social.recent";
    private final SocialBindingService service;
    private final UserAccountDeletionService deletion;

    public record Intent(long userId, String key, long expiry, boolean verify) implements Serializable {}

    @GetMapping
    @Operation(summary = "List additional login methods for the signed-in account",
            description = "Only enabled methods eligible for binding are returned.")
    public List<SocialBindingService.Option> options(@AuthenticationPrincipal SparkleUserDetails principal) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return service.options(principal.getUserId(), false);
    }

    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.UPDATE, target = Target.USER)
    @org.springframework.web.bind.annotation.DeleteMapping("/{key}")
    @Operation(summary = "Unlink an identity after signing in through another active method",
            description = "The last usable identity cannot be removed.")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink(@AuthenticationPrincipal SparkleUserDetails principal, @PathVariable String key,
                       HttpSession session) {
        if (principal == null || session.getAttribute(SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null
                || !(session.getAttribute(RECENT) instanceof Intent recent)
                || recent.userId() != principal.getUserId() || recent.expiry() < Instant.now().getEpochSecond()
                || recent.key().isBlank()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        deletion.revokeSessions(service.unlink(principal.getUserId(), key, recent.key()));
        session.invalidate();
    }

    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.IGNORE, target = Target.USER)
    @PostMapping("/{key}")
    @Operation(summary = "Begin linking an identity after a recent browser sign-in",
            description = "Continue to the provider in the same browser session to prove ownership.")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void begin(@AuthenticationPrincipal SparkleUserDetails principal, @PathVariable String key,
                      HttpSession session) {
        prepare(service, principal, key, session, false);
    }

    public static void prepare(SocialBindingService service, SparkleUserDetails principal, String key,
                               HttpSession session, boolean verify) {
        long now = Instant.now().getEpochSecond();
        if (principal == null || session.getAttribute(SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null
                || session.getAttribute(UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE) != null
                || !(session.getAttribute(RECENT) instanceof Intent recent)
                || recent.userId() != principal.getUserId() || recent.expiry() < now
                || service.options(principal.getUserId(), verify).stream().noneMatch(o -> o.key().equals(key) && !o.bound())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        session.setAttribute(INTENT, new Intent(principal.getUserId(), key, now + 300, verify));
    }
}
