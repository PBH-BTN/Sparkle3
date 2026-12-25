package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.AfdianMessageImportModels.ImportRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AfdianMessageImportModels.ImportStatus;
import com.ghostchu.btn.sparkle.controller.admin.dto.AfdianMessageImportModels.PendingLicense;
import com.ghostchu.btn.sparkle.controller.admin.dto.AfdianMessageImportModels.MatchRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AfdianModels.SettingsUpdateRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AfdianModels.SettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AfdianModels.SyncResult;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AfdianIntegrationService;
import com.ghostchu.btn.sparkle.service.AfdianMessageImportService;
import com.ghostchu.btn.sparkle.service.AfdianMessageLicenseWriter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.MEMBERSHIPS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Afdian administration")
@RequestMapping("/api/admin/afdian")
@RequiredArgsConstructor
public class AdminAfdianController {
    private final AfdianIntegrationService afdianService;
    private final AfdianMessageImportService messageImportService;
    private final AfdianMessageLicenseWriter messageLicenseWriter;

    @Operation(
            summary = "List pending historical license matches",
            description = "Lists imported licenses that still need to be linked to a completed Afdian order, with the "
                    + "license identifier, Afdian account and issue time."
    )
    @ApiResponse(responseCode = "200", description = "Historical licenses awaiting a completed-order match.",
            useReturnTypeSchema = true)
    @GetMapping("/message-license-import/pending")
    public List<PendingLicense> pendingImports() {
        return messageLicenseWriter.pending();
    }

    @Operation(
            summary = "Match a historical license to an order",
            description = "Links a pending historical license to a completed order for its Afdian account."
    )
    @ApiResponse(responseCode = "200", description = "The license was matched to the order.", content = @Content)
    @ApiResponse(responseCode = "400",
            description = "The license or order number is invalid, or no completed order matches the Afdian account.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "The license is no longer awaiting a match.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = MEMBERSHIPS, operation = IGNORE, independent = true)
    @PostMapping("/message-license-import/match")
    public void matchImport(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "licenseId": "27b931f7-6983-49d5-9468-240adef37ab7",
                      "orderId": "AFDIAN-ORDER-1042"
                    }
                    """)))
            @RequestBody MatchRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        messageLicenseWriter.resolve(request, principal == null ? null : principal.getUserId());
    }

    @Operation(
            summary = "Read historical license import progress",
            description = "Returns the latest message-history import state and counts for scanned dialogs, processed "
                    + "messages, and license outcomes."
    )
    @ApiResponse(responseCode = "200", description = "Current import state and counters.",
            useReturnTypeSchema = true)
    @GetMapping("/message-license-import")
    public ImportStatus importStatus() {
        return messageImportService.status();
    }

    @Operation(
            summary = "Start historical license import",
            description = "Starts a background scan of Afdian dialogs for historically issued PeerBanHelper licenses. "
                    + "Poll the GET operation for progress and outcomes."
    )
    @ApiResponse(responseCode = "200", description = "The scan was started. The response contains its current state.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The session credential is invalid or the supplied license verification key could not be "
                    + "read.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "A message-history import is already running.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = MEMBERSHIPS, operation = CREATE, target = Target.LICENSE, independent = true)
    @PostMapping("/message-license-import")
    public ImportStatus importMessages(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "authToken": "afdian_example_session_credential"
                    }
                    """)))
            @RequestBody ImportRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return messageImportService.start(request, principal == null ? null : principal.getUserId());
    }

    @Operation(
            summary = "Read Afdian integration settings",
            description = "Returns Afdian synchronization configuration, credential presence, linked accounts, recent "
                    + "donations and licenses."
    )
    @ApiResponse(responseCode = "200", description = "Afdian settings, order and license summaries, and binding information.",
            useReturnTypeSchema = true)
    @GetMapping
    public SettingsView settings() {
        return afdianService.settings();
    }

    @Operation(
            summary = "Update Afdian integration settings",
            description = "Updates the Afdian account, API URL, access token, webhook secret and automatic synchronization "
                    + "setting. The response reports whether credentials are configured."
    )
    @ApiResponse(responseCode = "200", description = "Updated Afdian settings and account summaries.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The account identifier, API base URL, replacement token, or webhook secret is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = MEMBERSHIPS, operation = UPDATE, target = Target.LICENSE, independent = true)
    @PutMapping("/settings")
    public SettingsView updateSettings(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "userId": "illustrative-creator-id",
                      "apiBaseUrl": "https://afdian.com/api/open",
                      "syncEnabled": true,
                      "clearToken": false,
                      "clearWebhookSecret": false
                    }
                    """)))
            @RequestBody SettingsUpdateRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (request == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Afdian settings are required");
        }
        afdianService.updateSettings(
                request.userId(),
                request.accessToken(),
                Boolean.TRUE.equals(request.clearToken()),
                request.webhookSecret(),
                Boolean.TRUE.equals(request.clearWebhookSecret()),
                request.apiBaseUrl(),
                request.syncEnabled(),
                principal == null ? null : principal.getUserId()
        );
        return afdianService.settings();
    }

    @Operation(
            summary = "Synchronize Afdian orders",
            description = "Synchronizes Afdian orders immediately, including when automatic synchronization is disabled. "
                    + "The result reports scanned pages, orders and updated bindings."
    )
    @ApiResponse(responseCode = "200", description = "Synchronization outcome and order and binding counts.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409",
            description = "An Afdian synchronization is already running.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502",
            description = "The Afdian API request failed or returned incomplete order data.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503",
            description = "The Afdian integration is not configured.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = MEMBERSHIPS, operation = EXECUTE, target = Target.LICENSE, independent = true)
    @PostMapping("/sync")
    public SyncResult sync() throws BusinessException {
        return afdianService.syncNow();
    }
}
