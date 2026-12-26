package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.account.UserAccountDeletionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.ACCOUNT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Account Deletion")
@RequestMapping("/api/ui/account-deletion")
@RequiredArgsConstructor
public class AccountDeletionApiController {
    private final UserAccountDeletionService deletionService;

    @GetMapping
    @Operation(summary = "Read account deletion status",
        description = "Returns the current account's deletion state and schedule. A pending request puts final deletion after the seven-day cooling period.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public UserAccountDeletionService.AccountDeletionStatus status(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return deletionService.status(requireUserId(principal));
    }

    @AuditWrite(module = ACCOUNT, operation = UPDATE, target = Target.USER)
    @PostMapping("/reauthorize")
    @Operation(summary = "Reauthorize a bound identity for account deletion",
            description = "Retain the browser session through reauthorization with the same bound account.")
    @ApiResponse(responseCode = "200", description = "OK",
        headers = @Header(name = "Set-Cookie", description = "Sparkle session cookie, when this request starts a new session.", schema = @Schema(type = "string")),
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "System accounts cannot be deleted, or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "No verified binding exists, or deletion is already pending or completed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ReauthenticationResponse reauthorize(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "github") String instance,
            HttpSession session
    ) throws BusinessException {
        if (session.getAttribute(com.ghostchu.btn.sparkle.service.SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null
                || session.getAttribute(SocialBindingController.INTENT) != null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        var intent = deletionService.createReauthenticationIntent(requireUserId(principal), instance);
        session.setAttribute(
                UserAccountDeletionService.REAUTH_SESSION_ATTRIBUTE,
                intent
        );
        return new ReauthenticationResponse("/oauth2/authorization/" + instance);
    }

    private long requireUserId(SparkleUserDetails principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return principal.getUserId();
    }

    public record ReauthenticationResponse(
            @Schema(description = "Redirect Url.")
            String redirectUrl
        ) {
    }
}
