package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.StorageModels.BanHistoryDeletePreview;
import com.ghostchu.btn.sparkle.controller.admin.dto.StorageModels.BanHistoryDeleteResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.StorageModels.StorageOverview;
import com.ghostchu.btn.sparkle.controller.admin.dto.StorageModels.TableStorageView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.AdminStorageService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/storage")
@RequiredArgsConstructor
public class AdminStorageController {
    private final AdminStorageService storageService;

    @GetMapping("/tables")
    @Operation(summary = "List database tables and hypertables",
            description = "Reports database relation sizes, TimescaleDB policy state and disk space information.")
    @ApiResponse(responseCode = "200", description = "Storage rows and available policy settings for each relation.",
            useReturnTypeSchema = true)
    public StorageOverview tables() {
        return storageService.overview();
    }

    @GetMapping("/hypertables/{schema}/{table}")
    @Operation(summary = "Inspect a single database table or hypertable",
            description = "Returns storage metrics and TimescaleDB policy settings for the selected relation.")
    @ApiResponse(responseCode = "200", description = "Storage details and policies for the selected relation.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "The relation does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public TableStorageView table(
            @Parameter(name = "schema", in = ParameterIn.PATH, required = true,
                    description = "PostgreSQL schema name.")
            @PathVariable String schema,
            @Parameter(name = "table", in = ParameterIn.PATH, required = true,
                    description = "PostgreSQL table or hypertable name.")
            @PathVariable String table
    ) throws BusinessException {
        return storageService.table(schema, table);
    }

    @AuditWrite(module = DATA, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/hypertables/{schema}/{table}/compression-policy")
    @Operation(summary = "Update a hypertable compression policy",
            description = "Enables, replaces or removes the selected hypertable's compression policy and returns its current "
                    + "storage settings.")
    @ApiResponse(responseCode = "200", description = "Current storage details for the updated hypertable.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The relation is not a hypertable or a policy limit, column, or ordering is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The audit storage policy is fixed.")
    @ApiResponse(responseCode = "409", description = "TimescaleDB could not update the compression policy.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public TableStorageView updateCompressionPolicy(
            @Parameter(name = "schema", in = ParameterIn.PATH, required = true,
                description = "PostgreSQL schema name shown in the storage overview.")
            @PathVariable String schema,
            @Parameter(name = "table", in = ParameterIn.PATH, required = true,
                description = "TimescaleDB hypertable name shown in the storage overview.")
            @PathVariable String table,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "enabled": true,
                      "compressAfterDays": 7,
                      "scheduleHours": 24,
                      "segmentBy": "userapps_id,torrent_id",
                      "orderBy": "populate_time DESC"
                    }
                    """)))
            @RequestBody CompressionPolicyRequest request
    ) throws BusinessException {
        return storageService.updateCompressionPolicy(
                schema,
                table,
                request.enabled(),
                request.compressAfterDays(),
                request.scheduleHours(),
                request.segmentBy(),
                request.orderBy()
        );
    }

    @AuditWrite(module = DATA, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/hypertables/{schema}/{table}/retention-policy")
    @Operation(summary = "Update a hypertable retention policy",
            description = "Enables, replaces or removes the selected hypertable's retention policy and returns its current "
                    + "storage settings.")
    @ApiResponse(responseCode = "200", description = "Current storage details for the updated hypertable.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The relation is not a hypertable or a policy age or schedule is out of range.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The audit storage policy is fixed.")
    @ApiResponse(responseCode = "409", description = "TimescaleDB could not update the retention policy.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public TableStorageView updateRetentionPolicy(
            @Parameter(name = "schema", in = ParameterIn.PATH, required = true,
                description = "PostgreSQL schema name shown in the storage overview.")
            @PathVariable String schema,
            @Parameter(name = "table", in = ParameterIn.PATH, required = true,
                description = "TimescaleDB hypertable name shown in the storage overview.")
            @PathVariable String table,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "enabled": true,
                      "dropAfterDays": 90,
                      "scheduleHours": 24
                    }
                    """)))
            @RequestBody RetentionPolicyRequest request
    ) throws BusinessException {
        return storageService.updateRetentionPolicy(
                schema,
                table,
                request.enabled(),
                request.dropAfterDays(),
                request.scheduleHours()
        );
    }

    @AuditWrite(module = DATA, operation = IGNORE)
    @PostMapping("/ban-history/preview-delete")
    @Operation(summary = "Preview ban history deletion",
            description = "Returns eligible chunk counts for a hypertable or an eligible row count for a plain table.")
    @ApiResponse(responseCode = "200", description = "Estimated matching rows or affected chunks. No data is removed.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The cutoff is missing or in the future.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The server could not inspect the TimescaleDB chunks.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public BanHistoryDeletePreview previewBanHistoryDelete(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "cutoff": "2025-01-01T00:00:00Z"
                    }
                    """)))
            @RequestBody CutoffRequest request
    )
            throws BusinessException {
        return storageService.previewBanHistoryDelete(request.cutoff());
    }

    @AuditWrite(module = DATA, operation = DELETE, target = Target.SETTINGS)
    @PostMapping("/ban-history/delete")
    @Operation(summary = "Delete older ban history",
            description = "Permanently deletes eligible ban history before the cutoff. Preview the deletion before sending the "
                    + "required confirmation. Returns the number of removed chunks or rows and schedules a refresh of ban "
                    + "history statistics.")
    @ApiResponse(responseCode = "200", description = "Deletion mode, affected count and applied cutoff.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The cutoff is missing or in the future, or the confirmation phrase is incorrect.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public BanHistoryDeleteResult deleteBanHistory(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "cutoff": "2025-01-01T00:00:00Z",
                      "confirmation": "DELETE BAN_HISTORY"
                    }
                    """)))
            @RequestBody DeleteRequest request
    )
            throws BusinessException {
        return storageService.deleteBanHistory(request.cutoff(), request.confirmation());
    }

    public record CompressionPolicyRequest(
            @Schema(description = "Whether a scheduled compression policy should be enabled.")
            boolean enabled,
            @Schema(description = "Age of eligible chunks in days. Use 1 to 36500 when enabled.")
            int compressAfterDays,
            @Schema(description = "Time between scheduled runs in hours. Use 1 to 720 when enabled.")
            int scheduleHours,
            @Schema(description = "Comma-separated column names used to group compressed rows.")
            String segmentBy,
            @Schema(description = "Ordering columns for compressed rows. Supports ASC, DESC, NULLS FIRST and NULLS LAST.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String orderBy
    ) {
    }

    public record RetentionPolicyRequest(
            @Schema(description = "Whether a scheduled retention policy should be enabled.")
            boolean enabled,
            @Schema(description = "Age of chunks eligible for deletion in days. Use 1 to 36500 when enabled.")
            int dropAfterDays,
            @Schema(description = "Time between scheduled runs in hours. Use 1 to 720 when enabled.")
            int scheduleHours
    ) {
    }

    public record CutoffRequest(
            @Schema(description = "Past or current cutoff used to select old ban history.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            OffsetDateTime cutoff
    ) {
    }

    public record DeleteRequest(
            @Schema(description = "Past or current cutoff. For a hypertable, eligible chunks end at or before this time.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            OffsetDateTime cutoff,
            @Schema(description = "Exact confirmation phrase for deletion.",
                    allowableValues = "DELETE BAN_HISTORY", requiredMode = Schema.RequiredMode.REQUIRED)
            String confirmation
    ) {
    }
}
