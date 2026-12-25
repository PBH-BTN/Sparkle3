package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminPendingBadgeModels.PendingBadgesResponse;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.admin.AdminPendingBadgeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Admin Pending Badges")
@RequestMapping("/api/admin/pending-badges")
@RequiredArgsConstructor
public class AdminPendingBadgeController {
    private final AdminPendingBadgeService badgeService;
    private final IUserService userService;

    @GetMapping
    @Operation(summary = "Read pending admin todo badge counts",
            description = "Returns pending review and todo counts visible to the current administrator or moderator, keyed by badge ID and admin page ID.")
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    public PendingBadgesResponse list(@AuthenticationPrincipal SparkleUserDetails principal) {
        var user = principal == null ? null : userService.getById(principal.getUserId());
        return badgeService.getBadges(AdminPolicy.isAdmin(user));
    }
}
