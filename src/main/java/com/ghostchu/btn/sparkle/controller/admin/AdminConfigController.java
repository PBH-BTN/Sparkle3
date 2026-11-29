package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.RuntimeConfigView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Runtime configuration")
@RequestMapping("/api/admin/config")
@RequiredArgsConstructor
public class AdminConfigController {
    private final AdminConfigService configService;

    @Operation(
            summary = "Read runtime configuration",
            description = "Returns effective settings for the BTN protocol version range, feature switches, swarm "
                    + "statistics, homepage access and the contact email template."
    )
    @ApiResponse(responseCode = "200", description = "Effective combined runtime settings.",
            useReturnTypeSchema = true)
    @GetMapping
    public RuntimeConfigView get() {
        return configService.get();
    }

    @Operation(
            summary = "Update runtime configuration",
            description = "Updates the combined runtime settings. For an individual settings form, use the corresponding "
                    + "/api/admin/settings operation."
    )
    @ApiResponse(responseCode = "200", description = "Effective settings after saving the submitted values.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The protocol version range, statistics interval or window, or contact email template "
                    + "violates its limits.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping
    public RuntimeConfigView update(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "protocolMinVersion": 20,
                      "protocolMaxVersion": 20,
                      "queryIpPowCaptcha": true,
                      "clientDiscoveryEnabled": true,
                      "swarmStatisticsEnabled": true,
                      "swarmStatisticsRefreshMinutes": 60,
                      "swarmStatisticsWindowDays": 7,
                      "homepageNetworkTrafficEnabled": true,
                      "homepageNetworkTrafficStaffOnly": false,
                      "homepageTotalLossStaffOnly": true,
                      "homepageReportedStaffOnly": false,
                      "homepageConfirmedStaffOnly": false,
                      "homepageActivityStaffOnly": false,
                      "homepageAverageLossStaffOnly": true,
                      "userContactEmailSubjectTemplate": "[Sparkle contact] {{title}}",
                      "userContactEmailBodyTemplate": "Message from {{senderName}}:\\n\\n{{content}}"
                    }
                    """)))
            @RequestBody RuntimeConfigView config,
            @AuthenticationPrincipal SparkleUserDetails principal
    )
            throws BusinessException {
        return configService.update(config, principal == null ? null : principal.getUserId());
    }
}
