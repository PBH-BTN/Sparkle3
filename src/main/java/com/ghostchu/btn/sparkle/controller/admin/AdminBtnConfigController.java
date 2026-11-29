package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtnConfigModels.BtnConfigView;
import com.ghostchu.btn.sparkle.controller.admin.dto.BtnConfigModels.UpdateBtnConfigRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.btn.AdminBtnConfigService;
import com.ghostchu.btn.sparkle.service.btn.AdminBtnConfigGroups;
import com.ghostchu.btn.sparkle.service.btn.BtnConfigCatalog;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import java.util.Map;
import java.util.stream.Collectors;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "BTN runtime configuration")
@RequestMapping("/api/admin/btn")
@RequiredArgsConstructor
public class AdminBtnConfigController {
    private final AdminBtnConfigService configService;

    @Operation(
            summary = "Read BTN runtime configuration",
            description = "Lists BTN runtime configuration, applicable per-field limits, and whether each value is "
                    + "overridden or configured."
    )
    @ApiResponse(responseCode = "200", description = "BTN configuration fields, values, sources, and supported limits.",
            useReturnTypeSchema = true)
    @GetMapping
    public BtnConfigView get() {
        return configService.get();
    }

    @Operation(
            summary = "Read BTN configuration editor paths",
            description = "Returns a map from BTN configuration key to its administration page path."
    )
    @ApiResponse(responseCode = "200", description = "Map from configuration key to administration page path.",
            useReturnTypeSchema = true)
    @GetMapping("/editors")
    public Map<String, String> editors() {
        return BtnConfigCatalog.definitions().stream()
                .collect(Collectors.toMap(
                        BtnConfigCatalog.Definition::key,
                        definition -> "/admin/btn/" + AdminBtnConfigGroups.groupOf(definition)));
    }

    @Operation(
            summary = "Read a group of BTN settings",
            description = "Targets a group of settings associated with one BTN administration form."
    )
    @ApiResponse(responseCode = "200", description = "Effective BTN settings for the selected group.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404",
            description = "The BTN configuration group does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/groups/{group}")
    public BtnConfigView getGroup(
            @Parameter(description = "BTN configuration group. Supported IDs are communication, reporting, rule-delivery, "
                    + "reporting-risk, query, ranking, ip-warning, measure, security, auto-accounts, "
                    + "retention, maintenance, points-timezone, mail-identities, cache.", required = true)
            @PathVariable String group
    ) throws BusinessException {
        return configService.getGroup(group);
    }

    @Operation(
            summary = "Update a group of BTN settings",
            description = "Targets a group of settings associated with one BTN administration form."
    )
    @ApiResponse(responseCode = "200", description = "Effective BTN settings for the updated group.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "No settings were supplied, a setting belongs to a different form, or a value is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The BTN configuration group does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/groups/{group}")
    public BtnConfigView updateGroup(
            @Parameter(description = "BTN configuration group. Supported IDs are communication, reporting, rule-delivery, "
                    + "reporting-risk, query, ranking, ip-warning, measure, security, auto-accounts, "
                    + "retention, maintenance, points-timezone, mail-identities, cache.", required = true)
            @PathVariable String group,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "values": {
                        "sparkle.ping.sync-banhistory.interval": "900000",
                        "sparkle.ping.sync-banhistory.random-initial-delay": "15000"
                      }
                    }
                    """)))
            @RequestBody UpdateBtnConfigRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return configService.updateGroup(group, request.values(), principal == null ? null : principal.getUserId());
    }

    @Operation(
            summary = "Update BTN runtime configuration",
            description = "Updates named BTN runtime settings across configuration groups. The result includes the "
                    + "effective values and value source."
    )
    @ApiResponse(responseCode = "200", description = "Effective BTN configuration after applying the supplied values.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "A configuration key is unrecognized, a value is invalid, or the requested values conflict.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping
    public BtnConfigView update(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "values": {
                        "sparkle.ping.config.min-protocol-version": "20",
                        "sparkle.ping.config.max-protocol-version": "20",
                        "sparkle.ping.heartbeat.interval": "300000"
                      }
                    }
                    """)))
            @RequestBody UpdateBtnConfigRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return configService.update(
                request.values(),
                principal == null ? null : principal.getUserId()
        );
    }
}
