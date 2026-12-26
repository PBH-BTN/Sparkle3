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
