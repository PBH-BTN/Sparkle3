package com.ghostchu.btn.sparkle.controller.ui;

import io.swagger.v3.oas.annotations.media.Schema;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.security.SocialRegistration;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/ui/social-registration")
public class SocialRegistrationController {
    private final SocialRegistration service;

    public record Form(
            @Schema(description = "Chosen public nickname") String nickname,
            @Schema(description = "Email address to verify") String email,
            @Schema(description = "Single-use six-digit email verification code") String code) {}

    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.IGNORE, target = Target.USER)
    @PostMapping("/verify")
    @Operation(summary = "Verify an email for a pending browser registration",
            description = "Sends a rate-limited code for the pending external identity.")
    public void verify(HttpServletRequest request,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json",
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(name = "request", value = """
                                    {"email": "reader@example.org"}
                                    """)))
            @RequestBody Form form) {
        service.send(request.getSession(), form.email());
    }

    @AuditWrite(module = Module.ACCOUNT, operation = OperationAuditModels.Operation.CREATE, target = Target.USER, actorIsCreatedUser = true)
    @PostMapping("/complete")
    @Operation(summary = "Register the pending identity using a single-use email code",
            description = "The email and code must match. Accounts are never merged by email.")
    public void complete(HttpServletRequest request,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json",
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(name = "request", value = """
                                    {"email": "reader@example.org", "code": "123456", "nickname": "Reader"}
                                    """)))
            @RequestBody Form form) {
        var session = request.getSession();
        var user = service.register(session, form.nickname(), form.email(), form.code());
        session.removeAttribute(SocialRegistration.PENDING);
        request.changeSessionId();
        var principal = new SparkleUserDetails(user, null);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
    }
}
