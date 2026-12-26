package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.service.SocialLoginService;
import com.ghostchu.btn.sparkle.service.SocialLoginService.Button;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import com.ghostchu.btn.sparkle.service.SocialBindingService;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequiredArgsConstructor
public class SocialLoginController {
    private final SocialLoginService service;
    private final com.ghostchu.btn.sparkle.service.SocialLoginTasks checks;
    private final SocialBindingService bindings;

    @GetMapping("/api/admin/social-login/candidates")
    @Operation(summary = "List deployed clients awaiting verification",
            description = "Only deployed clients without a catalog entry are eligible.")
    public List<SocialBindingService.Option> candidates(@AuthenticationPrincipal SparkleUserDetails principal) {
        return bindings.options(principal.getUserId(), true);
    }

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.EXECUTE, target = Target.SETTINGS)
    @PostMapping("/api/admin/social-login/{key}/verify")
    @Operation(summary = "Begin verifying a client without linking the administrator account",
            description = "Continue authorization in the same session to create an inactive entry.")
    public void verify(@AuthenticationPrincipal SparkleUserDetails principal, @PathVariable String key,
                       jakarta.servlet.http.HttpSession session) {
        com.ghostchu.btn.sparkle.controller.ui.SocialBindingController.prepare(bindings, principal, key, session, true);
    }

    @GetMapping("/api/admin/social-login")
    @Operation(summary = "List enabled and disabled login instances",
            description = "Includes published instances that are currently disabled.")
    public List<SocialBindingService.State> states() {
        return bindings.states();
    }

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS)
    @PutMapping("/api/admin/social-login/{key}/enabled")
    @Operation(summary = "Toggle a verified login instance while preserving administrator access",
            description = "Disabling requires a recently authenticated alternative and cannot remove the last usable instance.")
    public void toggle(@AuthenticationPrincipal SparkleUserDetails principal, @PathVariable String key,
                       @RequestParam boolean enabled, jakarta.servlet.http.HttpSession session) {
        if (session.getAttribute(com.ghostchu.btn.sparkle.service.SessionImpersonationService.ORIGINAL_USER_ID_ATTR) != null) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        }
        if (!enabled && (!(session.getAttribute(com.ghostchu.btn.sparkle.controller.ui.SocialBindingController.RECENT)
                instanceof com.ghostchu.btn.sparkle.controller.ui.SocialBindingController.Intent recent)
                || recent.userId() != principal.getUserId() || recent.expiry() < java.time.Instant.now().getEpochSecond()
                || recent.key().isBlank() || recent.key().equals(key)
                || Boolean.FALSE.equals(checks.health().get(recent.key()))
                || bindings.options(principal.getUserId(), false).stream().noneMatch(o -> o.bound() && o.key().equals(recent.key())))) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT);
        }
        bindings.toggle(principal.getUserId(), key, enabled);
    }

    @GetMapping("/api/ui/social-login")
    @Operation(summary = "List public login buttons in display order",
            description = "Disabled instances and server credentials are excluded.")
    public List<Button> buttons() {
        return service.buttons();
    }

    @AuditWrite(module = Module.CONFIGURATION, operation = OperationAuditModels.Operation.UPDATE, target = Target.SETTINGS)
    @PutMapping("/api/admin/social-login/buttons")
    @Operation(summary = "Update login button appearance and order (administrator only)",
            description = "Supply all enabled keys exactly once in the desired display order.")
    public void save(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json",
                            examples = @io.swagger.v3.oas.annotations.media.ExampleObject(name = "request", value = """
                                    [{"key": "github", "name": "GitHub"}]
                                    """)))
            @RequestBody List<Button> buttons) {
        service.save(buttons);
    }
}
