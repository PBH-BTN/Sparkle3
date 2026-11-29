package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.FeatureModels.FeatureAvailabilityView;
import com.ghostchu.btn.sparkle.service.AfdianSettingsService;
import com.ghostchu.btn.sparkle.service.MemberPlatformService;
import com.ghostchu.btn.sparkle.service.github.CommunityGroupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Feature Availability")
@RequestMapping("/api/ui/features")
@RequiredArgsConstructor
public class FeatureAvailabilityController {
    private final AfdianSettingsService afdianSettingsService;
    private final CommunityGroupService communityGroupService;
    private final MemberPlatformService memberPlatformService;

    @GetMapping
    @Operation(summary = "List available integrations and community features",
        description = "Indicates which integrations are configured and which community features can be offered in account settings.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public FeatureAvailabilityView features() {
        return new FeatureAvailabilityView(
                afdianSettingsService.configured(),
                communityGroupService.hasEnabledGroups(),
                memberPlatformService.anyConfigured()
        );
    }
}
