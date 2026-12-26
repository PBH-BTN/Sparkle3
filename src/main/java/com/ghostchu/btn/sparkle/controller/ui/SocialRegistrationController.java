package com.ghostchu.btn.sparkle.controller.ui;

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

    public record Form(String nickname, String email, String code) {}

    @PostMapping("/verify")
    @Operation(summary = "Verify an email for a pending browser registration")
    public void verify(HttpServletRequest request, @RequestBody Form form) {
        service.send(request.getSession(), form.email());
    }

    @PostMapping("/complete")
    @Operation(summary = "Register the pending identity using a single-use email code")
    public void complete(HttpServletRequest request, @RequestBody Form form) {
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
