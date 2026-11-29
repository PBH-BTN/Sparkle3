package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AnalyseModuleModels.ModuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AnalyseModuleModels.RunModuleResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.AnalyseModuleModels.UpdateModuleRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AnalyseModuleConfigService;
import com.ghostchu.btn.sparkle.service.AnalyseModuleScheduler;
import com.ghostchu.btn.sparkle.service.GeoIpCityBlacklistService;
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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = "Analysis modules")
@RequestMapping("/api/admin/modules")
@RequiredArgsConstructor
public class AdminAnalyseModuleController {
    private final AnalyseModuleConfigService moduleConfigService;
    private final AnalyseModuleScheduler moduleScheduler;
    private final GeoIpCityBlacklistService geoIpCityBlacklistService;
    private final PointsDynamicService pointsDynamicService;

    @Operation(
            summary = "List analysis modules",
            description = "Lists analysis modules, their scheduling settings and module-specific settings fields."
    )
    @ApiResponse(responseCode = "200", description = "Registered modules and their current configuration.",
            useReturnTypeSchema = true)
    @GetMapping
    public List<ModuleView> list() {
        return moduleConfigService.listModules();
    }

    @Operation(
            summary = "Update an analysis module",
            description = "Updates a module's enabled state, schedule and named configuration values. The response "
                    + "reflects the effective settings."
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
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        ModuleView updated = moduleConfigService.update(
                id,
                request.values() == null ? java.util.Map.of() : request.values(),
                principal == null ? null : principal.getUserId()
        );
        moduleScheduler.refreshSchedules();
        boolean dynamicToggleChanged = PointToggleService.SETTINGS_MODULE_ID.equals(id)
                && request.values() != null
                && request.values().keySet().stream()
                .anyMatch(field -> field.startsWith("dynamic-"));
        if (PointsDynamicService.MODULE_ID.equals(id) || dynamicToggleChanged) {
            pointsDynamicService.resetCursor();
        }
        if (GeoIpCityBlacklistService.MODULE_ID.equals(id) && updated.enabled()) {
            geoIpCityBlacklistService.requestRefresh(
                    principal == null ? null : principal.getUserId()
            );
        }
        return updated;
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
    @PostMapping("/{id}/run")
    public RunModuleResponse run(
            @Parameter(description = "Analysis module identifier from the module listing.", required = true)
            @PathVariable String id
    ) throws BusinessException {
        moduleScheduler.triggerNow(id);
        return new RunModuleResponse(id, true);
    }
}
