package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AbuseIpDbAdminModels.*;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.abuseipdb.AbuseIpDbReportScheduler;
import com.ghostchu.btn.sparkle.service.abuseipdb.AbuseIpDbReportService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.INTEGRATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "AbuseIPDB administration")
@RequestMapping("/api/admin/abuseipdb")
@RequiredArgsConstructor
public class AdminAbuseIpDbController {
    private final AbuseIpDbReportService reportService;
    private final AbuseIpDbReportScheduler reportScheduler;

    @GetMapping("/settings")
    @Operation(
            summary = "Read AbuseIPDB integration settings",
            description = "Administrator only. Returns the current AbuseIPDB configuration without exposing the stored API key."
    )
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    public SettingsView settings() {
        return reportService.settingsView();
    }

    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/settings")
    @Operation(
            summary = "Update AbuseIPDB integration settings",
            description = "Administrator only. Validates and persists AbuseIPDB query, guardrail, and scheduling settings, then refreshes the dynamic bulk-report schedule."
    )
    public SettingsView updateSettings(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = UpdateSettingsRequest.class),
                            examples = @ExampleObject(name = "settings", value = """
                                    {
                                      "clearApiKey": false,
                                      "queryEnabled": true,
                                      "maxAgeInDays": 90,
                                      "cacheTtlSeconds": 3600,
                                      "timeoutMs": 3000,
                                      "reportEnabled": true,
                                      "reportDryRun": true,
                                      "reportCooldownHours": 24,
                                      "reportExcludeAllowlist": true,
                                      "autoSingleEnabled": false,
                                      "autoSingleDailyCap": 200,
                                      "autoBulkEnabled": false,
                                      "autoBulkCron": "0 0 */6 * * *",
                                      "quotaReserveThreshold": 50,
                                      "defaultCategories": [19],
                                      "defaultCommentTemplate": "[PeerBanHelper BTN] Malicious peer {{ip}}"
                                    }
                                    """)))
            @RequestBody UpdateSettingsRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        SettingsView updated = reportService.updateSettings(request, principal.getUserId());
        reportScheduler.refreshSchedule();
        return updated;
    }

    @AuditWrite(module = INTEGRATIONS, operation = EXECUTE, target = Target.SETTINGS)
    @PostMapping("/test-connection")
    @Operation(
            summary = "Test AbuseIPDB API connectivity and quota",
            description = "Administrator only. Executes a lightweight check request with the stored API key and returns the observed rate-limit snapshot without exposing the key."
    )
    public TestConnectionResult testConnection() {
        return reportService.testConnection();
    }

    @GetMapping("/metadata")
    @Operation(
            summary = "Read AbuseIPDB categories, placeholders, rules, and IP tags",
            description = "Administrator or moderator. Returns the official category catalog, supported comment placeholders, rule providers, rule categories, and approved IP tags for UI selection."
    )
    public MetadataView metadata() {
        return reportService.metadata();
    }

    @AuditWrite(module = INTEGRATIONS, operation = IGNORE, target = Target.NONE)
    @PostMapping("/templates/preview")
    @Operation(
            summary = "Preview a rendered AbuseIPDB report comment template",
            description = "Administrator or moderator. Read-only preview that substitutes template placeholders using either live BTN context for the supplied IP or built-in sample values."
    )
    public TemplatePreviewResponse previewTemplate(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = TemplatePreviewRequest.class),
                            examples = @ExampleObject(name = "preview", value = """
                                    {
                                      "template": "[PeerBanHelper BTN] {{ip}} matched {{ruleName}}",
                                      "sourceType": "RULE_PROVIDER",
                                      "ruleName": "ProgressCheatBlocker"
                                    }
                                    """)))
            @RequestBody TemplatePreviewRequest request
    ) {
        return reportService.previewTemplate(request);
    }

    @GetMapping("/templates")
    @Operation(
            summary = "List manual AbuseIPDB report templates",
            description = "Administrator or moderator. Returns all preset manual report templates ordered by sortOrder and ID."
    )
    public List<TemplateView> listTemplates() {
        return reportService.listTemplates();
    }

    @AuditWrite(module = INTEGRATIONS, operation = CREATE, target = Target.SETTINGS)
    @PostMapping("/templates")
    @Operation(
            summary = "Create a manual AbuseIPDB report template",
            description = "Administrator only. Validates AbuseIPDB category IDs and comment template length before storing the preset template."
    )
    public TemplateView createTemplate(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = TemplateRequest.class),
                            examples = @ExampleObject(name = "template", value = """
                                    {
                                      "name": "Protocol Cheat",
                                      "categories": [15, 19],
                                      "commentTemplate": "[PeerBanHelper BTN] Malicious peer {{ip}}",
                                      "sortOrder": 10
                                    }
                                    """)))
            @RequestBody TemplateRequest request
    ) throws BusinessException {
        return reportService.createTemplate(request);
    }

    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.SETTINGS, targetVariable = "id")
    @PutMapping("/templates/{id}")
    @Operation(
            summary = "Update a manual AbuseIPDB report template",
            description = "Administrator only. Replaces the name, categories, template body, and sort order of an existing preset template."
    )
    public TemplateView updateTemplate(
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = TemplateRequest.class),
                            examples = @ExampleObject(name = "template", value = """
                                    {
                                      "name": "Protocol Cheat",
                                      "categories": [15, 19],
                                      "commentTemplate": "[PeerBanHelper BTN] Updated {{ip}}",
                                      "sortOrder": 10
                                    }
                                    """)))
            @RequestBody TemplateRequest request
    ) throws BusinessException {
        return reportService.updateTemplate(id, request);
    }

    @AuditWrite(module = INTEGRATIONS, operation = DELETE, target = Target.SETTINGS, targetVariable = "id")
    @DeleteMapping("/templates/{id}")
    @Operation(
            summary = "Delete a manual AbuseIPDB report template",
            description = "Administrator only. Removes the specified preset manual report template."
    )
    public void deleteTemplate(@PathVariable long id) throws BusinessException {
        reportService.deleteTemplate(id);
    }

    @GetMapping("/policies")
    @Operation(
            summary = "List automated AbuseIPDB report policies",
            description = "Administrator only. Returns configured rule and IP-tag automated reporting policies."
    )
    public List<PolicyView> listPolicies() {
        return reportService.listPolicies();
    }

    @AuditWrite(module = INTEGRATIONS, operation = CREATE, target = Target.RULE)
    @PostMapping("/policies")
    @Operation(
            summary = "Create an automated AbuseIPDB report policy",
            description = "Administrator only. Creates an automated rule or IP-tag policy using AUTO_BULK or AUTO_SINGLE delivery."
    )
    public PolicyView createPolicy(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = PolicyRequest.class),
                            examples = @ExampleObject(name = "policy", value = """
                                    {
                                      "name": "Overdownload Auto Bulk",
                                      "enabled": false,
                                      "sourceType": "RULE_CATEGORY",
                                      "sourceKey": "overdownload",
                                      "submitMode": "AUTO_BULK",
                                      "categories": [19, 20],
                                      "commentTemplate": null,
                                      "minBanCount": 3,
                                      "minDistinctApps": 2,
                                      "banWindowHours": 24,
                                      "includeUserTags": false,
                                      "includeSubscriptions": false
                                    }
                                    """)))
            @RequestBody PolicyRequest request
    ) throws BusinessException {
        return reportService.createPolicy(request);
    }

    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.RULE, targetVariable = "id")
    @PutMapping("/policies/{id}")
    @Operation(
            summary = "Update an automated AbuseIPDB report policy",
            description = "Administrator only. Updates targeting, thresholds, template override, and enabled status for an automated reporting policy."
    )
    public PolicyView updatePolicy(
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = PolicyRequest.class),
                            examples = @ExampleObject(name = "policy", value = """
                                    {
                                      "name": "Overdownload Auto Bulk",
                                      "enabled": true,
                                      "sourceType": "RULE_CATEGORY",
                                      "sourceKey": "overdownload",
                                      "submitMode": "AUTO_BULK",
                                      "categories": [19, 20],
                                      "commentTemplate": null,
                                      "minBanCount": 3,
                                      "minDistinctApps": 2,
                                      "banWindowHours": 24,
                                      "includeUserTags": false,
                                      "includeSubscriptions": false
                                    }
                                    """)))
            @RequestBody PolicyRequest request
    ) throws BusinessException {
        return reportService.updatePolicy(id, request);
    }

    @AuditWrite(module = INTEGRATIONS, operation = DELETE, target = Target.RULE, targetVariable = "id")
    @DeleteMapping("/policies/{id}")
    @Operation(
            summary = "Delete an automated AbuseIPDB report policy",
            description = "Administrator only. Deletes the policy definition without removing historical audit batches."
    )
    public void deletePolicy(@PathVariable long id) throws BusinessException {
        reportService.deletePolicy(id);
    }

    @AuditWrite(module = INTEGRATIONS, operation = CREATE, target = Target.RULE)
    @PostMapping("/reports/single")
    @Operation(
            summary = "Submit a single IP report to AbuseIPDB",
            description = "Administrator or moderator. Evaluates public-IP, allowlist, and cooldown guardrails before calling AbuseIPDB /api/v2/report (or recording DRY_RUN when enabled)."
    )
    public ManualSingleReportResponse submitSingle(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ManualSingleReportRequest.class),
                            examples = @ExampleObject(name = "singleReport", value = """
                                    {
                                      "ip": "203.0.113.42",
                                      "categories": [15, 19],
                                      "comment": "[PeerBanHelper BTN] Observed malicious peer behavior.",
                                      "ignoreCooldown": false
                                    }
                                    """)))
            @RequestBody ManualSingleReportRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return reportService.submitManualSingle(request, principal.getUserId());
    }

    @AuditWrite(module = INTEGRATIONS, operation = IGNORE, target = Target.NONE)
    @PostMapping("/reports/bulk/preview")
    @Operation(
            summary = "Preview a manual bulk AbuseIPDB report submission",
            description = "Administrator only. Read-only dry-run preflight that classifies candidate IPs and renders comments without calling AbuseIPDB or creating a batch."
    )
    public BulkPreviewResponse previewBulk(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ManualBulkRequest.class),
                            examples = @ExampleObject(name = "bulkPreview", value = """
                                    {
                                      "inputMode": "MANUAL",
                                      "rawIps": "203.0.113.10\\n198.51.100.25",
                                      "includeUserTags": false,
                                      "includeSubscriptions": false,
                                      "categories": [19],
                                      "commentTemplate": "[PeerBanHelper BTN] Malicious peer {{ip}}",
                                      "ignoreCooldown": false,
                                      "banWindowHours": 24,
                                      "extractCidrHits": false
                                    }
                                    """)))
            @RequestBody ManualBulkRequest request
    ) throws BusinessException {
        return reportService.previewManualBulk(request);
    }

    @AuditWrite(module = INTEGRATIONS, operation = EXECUTE, target = Target.TASK)
    @PostMapping("/reports/bulk")
    @Operation(
            summary = "Queue a manual bulk AbuseIPDB report submission",
            description = "Administrator only. Persists a PENDING batch and executes CSV bulk reporting asynchronously under the abuseipdb-manual-bulk-report task."
    )
    public BatchView submitBulk(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = ManualBulkRequest.class),
                            examples = @ExampleObject(name = "bulkSubmit", value = """
                                    {
                                      "inputMode": "MANUAL",
                                      "rawIps": "203.0.113.10\\n198.51.100.25",
                                      "includeUserTags": false,
                                      "includeSubscriptions": false,
                                      "categories": [19],
                                      "commentTemplate": "[PeerBanHelper BTN] Malicious peer {{ip}}",
                                      "ignoreCooldown": false,
                                      "banWindowHours": 24,
                                      "extractCidrHits": false
                                    }
                                    """)))
            @RequestBody ManualBulkRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return reportService.submitManualBulk(request, principal.getUserId());
    }

    @GetMapping("/batches")
    @Operation(
            summary = "List AbuseIPDB report batches",
            description = "Administrator only. Returns a paginated list of manual and automated AbuseIPDB report batches ordered newest first."
    )
    public PageResult<BatchView> listBatches(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return reportService.listBatches(page, size);
    }

    @GetMapping("/batches/{id}/records")
    @Operation(
            summary = "List records within an AbuseIPDB report batch",
            description = "Administrator only. Returns paginated per-IP outcomes for the specified batch with optional status filtering."
    )
    public PageResult<RecordView> listBatchRecords(
            @PathVariable long id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Optional record status filter.")
            @RequestParam(required = false) String status
    ) {
        return reportService.listBatchRecords(id, page, size, status);
    }

    @AuditWrite(module = INTEGRATIONS, operation = EXECUTE, target = Target.TASK, targetVariable = "id")
    @PostMapping("/batches/{id}/retry")
    @Operation(
            summary = "Retry failed records in an AbuseIPDB report batch",
            description = "Administrator only. Clones all FAILED records from the specified batch into a new bulk retry batch."
    )
    public BatchView retryBatch(
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return reportService.retryFailedBatch(id, principal.getUserId());
    }
}
