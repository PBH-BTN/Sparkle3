package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.PbhLicenseRevocationService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.MEMBERSHIPS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/memberships/license-revocations")
@RequiredArgsConstructor
public class AdminLicenseRevocationController {
    private final PbhLicenseRevocationService service;

    @GetMapping
    @Operation(summary = "List PeerBanHelper license revocations",
            description = "Lists revoked PeerBanHelper license fingerprints and their audit metadata. The effective page size "
                    + "is between 1 and 100.")
    @ApiResponse(responseCode = "200", description = "Page of revoked license fingerprints and audit records.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = LicenseRevocationPage.class)))
    public Map<String, Object> list(
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(page, size);
    }

    @AuditWrite(module = MEMBERSHIPS, operation = UPDATE, target = Target.LICENSE)
    @PostMapping
    @Operation(summary = "Revoke a PeerBanHelper license",
            description = "Revokes a license by issued license ID or license key. Issued licenses can also be deleted or have "
                    + "their issuance slot returned.")
    @ApiResponse(responseCode = "200", description = "License revoked. Returns an empty body.", content = @Content)
    @ApiResponse(responseCode = "400", description = "The license selection or revocation reason is invalid, or the requested options require an "
            + "issued license.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The selected issued license was not found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "An unmatched historical license needs reconciliation or a returned slot before deletion, or "
            + "its payload could not be read.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void revoke(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "licenseId": "27b931f7-6983-49d5-9468-240adef37ab7",
                      "reason": "Replaced a duplicate license issued to this account.",
                      "returnSlot": true,
                      "delete": false
                    }
                    """)))
            @RequestBody RevokeRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        service.revoke(request.licenseId(), request.licenseKey(), request.reason(), principal.getUserId(),
                Boolean.TRUE.equals(request.returnSlot()), Boolean.TRUE.equals(request.delete()));
    }

    public record RevokeRequest(
            @Schema(description = "UUID of an issued license. Supply this or licenseKey.")
            UUID licenseId,
            @Schema(description = "PeerBanHelper license key. Supply this or licenseId.",
                    accessMode = Schema.AccessMode.WRITE_ONLY)
            String licenseKey,
            @Schema(description = "Non-blank revocation reason, up to 500 characters after trimming.",
                    requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 500)
            String reason,
            @Schema(description = "Returns the issuance slot of an issued license if the slot has not been returned.")
            Boolean returnSlot,
            @Schema(description = "Removes an issued license from the active records when true.")
            Boolean delete
    ) {
        @Override
        public String toString() { return "RevokeRequest[redacted]"; }
    }

    @Schema(description = "Page of revoked PeerBanHelper license fingerprints.",
            requiredProperties = {"items", "total", "page", "size"})
    public record LicenseRevocationPage(
            @Schema(description = "Revocations on this page, most recent first.")
            List<LicenseRevocationEntry> items,
            @Schema(description = "Total number of revoked licenses.", minimum = "0")
            long total,
            @Schema(description = "Effective one-based page number.", minimum = "1")
            int page,
            @Schema(description = "Effective page size.", minimum = "1", maximum = "100")
            int size
    ) {
    }

    @Schema(description = "An entry in the license revocation audit log.",
            requiredProperties = {"fingerprint", "reason", "revokedAt", "revokedBy"})
    public record LicenseRevocationEntry(
            @Schema(description = "SHA-256 fingerprint of the revoked license.", pattern = "[0-9a-f]{64}")
            String fingerprint,
            @Schema(description = "Reason recorded when revoking the license.", maxLength = 500)
            String reason,
            @Schema(description = "Time the revocation was recorded.")
            OffsetDateTime revokedAt,
            @Schema(description = "Sparkle account ID of the operator, encoded as a decimal string.", example = "42")
            String revokedBy
    ) {
    }
}
