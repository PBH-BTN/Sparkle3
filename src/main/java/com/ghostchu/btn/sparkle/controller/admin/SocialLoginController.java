package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.SocialLoginService;
import com.ghostchu.btn.sparkle.service.SocialLoginService.Button;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class SocialLoginController {
    private final SocialLoginService service;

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
