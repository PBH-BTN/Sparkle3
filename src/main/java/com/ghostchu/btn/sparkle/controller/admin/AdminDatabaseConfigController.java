package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.DatabaseConfigModels.ConfigEntry;
import com.ghostchu.btn.sparkle.controller.admin.dto.DatabaseConfigModels.ConfigSummary;
import com.ghostchu.btn.sparkle.controller.admin.dto.DatabaseConfigModels.MigrationResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.DatabaseConfigModels.UpdateConfigRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.DatabaseConfigMigrationService;
import com.ghostchu.btn.sparkle.service.DatabaseConfigService;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Database-backed configuration")
@RequestMapping("/api/admin/database-config")
@RequiredArgsConstructor
public class AdminDatabaseConfigController {
    private final DatabaseConfigService configService;
    private final DatabaseConfigMigrationService migrationService;

    @Operation(
            summary = "List database-backed configuration",
            description = "Lists persisted configuration with source and effective override indicators. Sensitive values "
                    + "are masked."
    )
    @ApiResponse(responseCode = "200", description = "Configuration entries matching the optional filters.",
            useReturnTypeSchema = true)
    @GetMapping
    public List<ConfigEntry> list(
            @Parameter(description = "Partial match against a configuration key or stored value.")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "Exact configuration group from the configuration summary.")
            @RequestParam(required = false) String group
    ) {
        return configService.list(keyword, group);
    }

    @Operation(
            summary = "Read configuration summary",
            description = "Reports configuration counts, groups and last update time."
    )
    @ApiResponse(responseCode = "200", description = "Configuration counts, available groups and last modification time.",
            useReturnTypeSchema = true)
    @GetMapping("/summary")
    public ConfigSummary summary() {
        return configService.summary();
    }

    @Operation(
            summary = "Import default configuration into the database",
            description = "Imports supported default configuration and reports how many entries were scanned, inserted, "
                    + "updated or skipped."
    )
    @ApiResponse(responseCode = "200", description = "Migration counts and completion time.",
            useReturnTypeSchema = true)
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PostMapping("/migrate")
    public MigrationResult migrate() {
        return migrationService.migrateNow();
    }

    @Operation(
            summary = "Update a database-backed configuration entry",
            description = "Updates an existing editable configuration entry. A higher-priority environment value can "
                    + "still determine the effective setting."
    )
    @ApiResponse(responseCode = "200", description = "The entry after updating its stored value.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The key or value is invalid, the entry is sensitive, or the value fails validation for "
                    + "that setting.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The configuration key does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping
    public ConfigEntry update(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "key": "sparkle.career.dedup-retention-days",
                      "value": "14"
                    }
                    """)))
            @RequestBody UpdateConfigRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    )
            throws BusinessException {
        return configService.update(
                request.key(),
                request.value(),
                principal == null ? null : principal.getUserId()
        );
    }
}
