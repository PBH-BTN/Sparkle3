package com.ghostchu.btn.sparkle.controller.admin;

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
    private final SocialBindingService bindings;

    @GetMapping("/api/admin/social-login/candidates")
    @Operation(summary = "List deployed clients awaiting verification")
    public List<SocialBindingService.Option> candidates(@AuthenticationPrincipal SparkleUserDetails principal) {
        return bindings.options(principal.getUserId(), true);
    }

    @PostMapping("/api/admin/social-login/{key}/verify")
    @Operation(summary = "Begin verifying a client without linking the administrator account")
    public void verify(@AuthenticationPrincipal SparkleUserDetails principal, @PathVariable String key,
                       jakarta.servlet.http.HttpSession session) {
        com.ghostchu.btn.sparkle.controller.ui.SocialBindingController.prepare(bindings, principal, key, session, true);
    }

    @GetMapping("/api/admin/social-login")
    @Operation(summary = "List enabled and disabled login instances")
    public List<SocialBindingService.State> states() {
        return bindings.states();
    }

    @PutMapping("/api/admin/social-login/{key}/enabled")
    @Operation(summary = "Toggle a verified login instance while preserving administrator access")
    public void toggle(@AuthenticationPrincipal SparkleUserDetails principal, @PathVariable String key,
                       @RequestParam boolean enabled) {
        bindings.toggle(principal.getUserId(), key, enabled);
    }

    @GetMapping("/api/ui/social-login")
    @Operation(summary = "List public login buttons in display order")
    public List<Button> buttons() {
        return service.buttons();
    }

    @PutMapping("/api/admin/social-login/buttons")
    @Operation(summary = "Update login button appearance and order (administrator only)")
    public void save(@RequestBody List<Button> buttons) {
        service.save(buttons);
    }
}
