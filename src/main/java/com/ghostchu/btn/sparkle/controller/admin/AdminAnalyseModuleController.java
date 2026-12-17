package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.AnalyseModuleModels.ModuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AnalyseModuleModels.RunModuleResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.AnalyseModuleModels.UpdateModuleRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AnalyseModuleConfigService;
import com.ghostchu.btn.sparkle.service.AnalyseModuleScheduler;
import com.ghostchu.btn.sparkle.service.GeoIpCityBlacklistService;
import com.ghostchu.btn.sparkle.service.GeoIpPermissiveService;
import com.ghostchu.btn.sparkle.service.points.PointToggleService;
import com.ghostchu.btn.sparkle.service.points.PointsDynamicService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.TASKS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Analysis modules")
@RequestMapping("/api/admin/modules")
@RequiredArgsConstructor
public class AdminAnalyseModuleController {
    private final AnalyseModuleConfigService moduleConfigService;
    private final AnalyseModuleScheduler moduleScheduler;
    private final GeoIpCityBlacklistService geoIpCityBlacklistService;
    private final GeoIpPermissiveService geoIpPermissiveService;
    private final PointsDynamicService pointsDynamicService;

    @Operation(
            summary = "List analysis modules",
            description = "Lists analysis module settings. Points and GeoIP city blacklist settings require an administrator."
    )
    @ApiResponse(responseCode = "200", description = "Registered modules and their current configuration.",
            useReturnTypeSchema = true)
    @GetMapping
    public List<ModuleView> list(
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator
    ) {
        List<ModuleView> modules = moduleConfigService.listModules();
        return administrator ? modules : modules.stream().filter(module -> moderatorModule(module.id())).toList();
    }

    @Operation(
            summary = "Update an analysis module",
            description = "Updates a module's configuration. Administrators are required for schedules, enablement, "
                    + "points rules and GeoIP city blacklist settings."
    )
    @ApiResponse(responseCode = "200", description = "Effective configuration for the updated module.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "A module field name or value is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The analysis module does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = TASKS, operation = UPDATE, target = Target.TASK)
    @PutMapping("/{id}")
    public ModuleView update(
            @Parameter(description = "Analysis module identifier from the module listing.", required = true)
            @PathVariable String id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "values": {
                        "enabled": "true"
                      }
                    }
                    """)))
            @RequestBody UpdateModuleRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator
    ) throws BusinessException {
        Map<String, String> values = request.values() == null ? Map.of() : request.values();
        if (!administrator && (!moderatorModule(id) || values.containsKey("schedule") || values.containsKey("enabled"))) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "You do not have permission to change these settings");
        }
        ModuleView updated = moduleConfigService.update(id, values, principal == null ? null : principal.getUserId());
        moduleScheduler.refreshSchedules();
        boolean dynamicToggleChanged = PointToggleService.SETTINGS_MODULE_ID.equals(id)
                && values.keySet().stream()
                .anyMatch(field -> field.startsWith("dynamic-"));
        if (PointsDynamicService.MODULE_ID.equals(id) || dynamicToggleChanged) {
            pointsDynamicService.resetCursor();
        }
        if (GeoIpCityBlacklistService.MODULE_ID.equals(id) && updated.enabled()) {
            geoIpCityBlacklistService.requestRefresh(
                    principal == null ? null : principal.getUserId()
            );
        }
        if (GeoIpPermissiveService.MODULE_ID.equals(id) && updated.enabled()) {
            geoIpPermissiveService.requestRefresh(
                    principal == null ? null : principal.getUserId()
            );
        }
        return updated;
    }

    private static boolean moderatorModule(String id) {
        return !id.startsWith("points-")
                && !GeoIpCityBlacklistService.MODULE_ID.equals(id)
                && !GeoIpPermissiveService.MODULE_ID.equals(id);
    }

    @Operation(
            summary = "Run an analysis module immediately",
            description = "Starts an enabled analysis module asynchronously and returns its ID."
    )
    @ApiResponse(responseCode = "200", description = "The module was accepted for background execution.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The analysis module is disabled.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The analysis module does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "The analysis module is already running.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = TASKS, operation = EXECUTE, target = Target.TASK, submitted = true)
    @PostMapping("/{id}/run")
    public RunModuleResponse run(
            @Parameter(description = "Analysis module identifier from the module listing.", required = true)
            @PathVariable String id
    ) throws BusinessException {
        moduleScheduler.triggerNow(id);
        return new RunModuleResponse(id, true);
    }
}
