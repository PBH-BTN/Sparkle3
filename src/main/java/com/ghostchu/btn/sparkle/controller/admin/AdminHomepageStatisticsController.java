package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.AdminResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.ConfigUpdate;
import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.RefreshRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.HomepageStatisticsRefreshService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Homepage statistics administration")
@RequestMapping("/api/admin/homepage-statistics")
@RequiredArgsConstructor
public class AdminHomepageStatisticsController {
    private final HomepageStatisticsRefreshService refreshService;

    @Operation(
            summary = "Read homepage statistics refresh status",
            description = "Returns each homepage statistics module's enable flag, cron schedule, refresh activity, "
                    + "next scheduled time, and last outcome."
    )
    @ApiResponse(responseCode = "200", description = "Current status of the homepage statistics modules.",
            useReturnTypeSchema = true)
    @GetMapping
    public AdminResponse status() {
        return refreshService.getStatus();
    }

    @Operation(
            summary = "Update homepage refresh settings",
            description = "Updates one or more homepage refresh modules. Each module uses a Spring 6-field cron "
                    + "expression, or '-' to disable scheduled refreshes. Omitted modules retain their settings."
    )
    @ApiResponse(responseCode = "200", description = "Current status and configuration of all homepage statistics modules.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "No module changes were provided, a specified module is unknown, or a cron expression is "
                    + "invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = DATA, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/config")
    public AdminResponse updateConfig(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "modules": [
                        {
                          "module": "network-charts",
                          "enabled": true,
                          "schedule": "0 */15 * * * *"
                        }
                      ]
                    }
                    """)))
            @RequestBody @NotNull ConfigUpdate update,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return refreshService.updateConfig(
                update,
                principal == null ? null : principal.getUserId()
        );
    }

    @Operation(
            summary = "Refresh homepage statistics immediately",
            description = "Requests an immediate background refresh of one homepage module or all modules. Returns "
                    + "current status so callers can poll for completion."
    )
    @ApiResponse(responseCode = "200", description = "Current module status after requesting a refresh.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The requested module does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "The IP flag statistics module was requested explicitly while disabled.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = DATA, operation = EXECUTE, target = Target.SETTINGS, submitted = true, independent = true)
    @PostMapping("/refresh")
    public AdminResponse refresh(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "module": "network-charts"
                    }
                    """)))
            @RequestBody(required = false) RefreshRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return refreshService.requestRefresh(
                request == null ? null : request.module(),
                principal == null ? null : principal.getUserId()
        );
    }
}
