package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminSettingsModels.*;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AdminSettingsService;
import com.ghostchu.btn.sparkle.service.IUserSwarmStatisticsService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/settings")
@RequiredArgsConstructor
public class AdminSettingsController {
    private final AdminSettingsService settings;
    private final IUserSwarmStatisticsService swarmStatisticsService;

    @GetMapping("/statistics")
    @Operation(summary = "Read traffic ranking settings",
            description = "Returns the traffic ranking enable flag and aggregation window in UTC calendar days.")
    @ApiResponse(responseCode = "200", description = "Current traffic ranking configuration.",
            useReturnTypeSchema = true)
    public StatisticsSettings statistics() {
        return settings.statistics();
    }

    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/statistics")
    @Operation(summary = "Update traffic ranking settings",
            description = "Updates traffic ranking settings. Other runtime settings retain their existing values.")
    @ApiResponse(responseCode = "200", description = "Updated traffic ranking configuration.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The aggregation window is out of bounds.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public StatisticsSettings updateStatistics(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "enabled": true,
                      "windowDays": 7
                    }
                    """)))
            @RequestBody StatisticsSettings body,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return settings.updateStatistics(body, principal.getUserId());
    }

    @AuditWrite(module = CONFIGURATION, operation = EXECUTE, target = Target.SETTINGS)
    @PostMapping("/statistics/clear-cache")
    @Operation(summary = "Clear traffic ranking cache",
            description = "Invalidates the cached traffic leaderboard and personal rank entries in Redis so the next request recomputes from daily traffic totals.")
    @ApiResponse(responseCode = "200", description = "Traffic ranking cache invalidated.",
            useReturnTypeSchema = true)
    public StatisticsCacheClearResult clearStatisticsCache() {
        swarmStatisticsService.clearRankingCache();
        return new StatisticsCacheClearResult(true);
    }

    @GetMapping("/homepage-display")
    @Operation(summary = "Read homepage display settings",
            description = "Returns visibility settings for the homepage network traffic display and its individual metrics.")
    @ApiResponse(responseCode = "200", description = "Current homepage visibility settings and display options.",
            useReturnTypeSchema = true)
    public HomepageDisplaySettings homepageDisplay() {
        return settings.homepageDisplay();
    }

    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/homepage-display")
    @Operation(summary = "Update homepage display settings",
            description = "Updates homepage network traffic visibility. Each staff-only flag independently restricts its metric "
                    + "to staff.")
    @ApiResponse(responseCode = "200", description = "Effective homepage display settings.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The replacement settings body is missing or malformed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public HomepageDisplaySettings updateHomepageDisplay(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "enabled": true,
                      "activityStaffOnly": false,
                      "averageLossStaffOnly": true,
                      "confirmedStaffOnly": false,
                      "reportedStaffOnly": false,
                      "totalLossStaffOnly": true
                    }
                    """)))
            @RequestBody HomepageDisplaySettings body,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return settings.updateHomepageDisplay(body, principal.getUserId());
    }

    @GetMapping("/contact-template")
    @Operation(summary = "Read contact email templates",
            description = "Returns the subject and body templates used when delivering a user contact email.")
    @ApiResponse(responseCode = "200", description = "Current contact message subject and body templates.",
            useReturnTypeSchema = true)
    public ContactTemplateSettings contactTemplate() {
        return settings.contactTemplate();
    }

    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/contact-template")
    @Operation(summary = "Update contact email templates",
            description = "Updates both user contact email templates. The title and content placeholders are substituted during "
                    + "delivery.")
    @ApiResponse(responseCode = "200", description = "Validated contact templates after saving.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A required placeholder is missing or the subject or body exceeds its length limit.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ContactTemplateSettings updateContactTemplate(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "subject": "[Sparkle contact] {{title}}",
                      "body": "Message from {{senderName}}:\\n\\n{{content}}"
                    }
                    """)))
            @RequestBody ContactTemplateSettings body,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return settings.updateContactTemplate(body, principal.getUserId());
    }

    @GetMapping("/features")
    @Operation(summary = "Read site feature settings",
            description = "Returns the current site feature switch for client discovery.")
    @ApiResponse(responseCode = "200", description = "Current site feature availability and visibility settings.",
            useReturnTypeSchema = true)
    public SiteFeatureSettings features() {
        return settings.features();
    }

    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/features")
    @Operation(summary = "Update site feature settings",
            description = "Enables or disables client discovery without changing the remaining site settings.")
    @ApiResponse(responseCode = "200", description = "Effective site feature settings.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The replacement settings body is missing or malformed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public SiteFeatureSettings updateFeatures(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "clientDiscoveryEnabled": true
                    }
                    """)))
            @RequestBody SiteFeatureSettings body,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return settings.updateFeatures(body, principal.getUserId());
    }
}
