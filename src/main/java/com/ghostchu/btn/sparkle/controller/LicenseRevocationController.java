package com.ghostchu.btn.sparkle.controller;

import com.ghostchu.btn.sparkle.service.PbhLicenseRevocationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class LicenseRevocationController {
    private final PbhLicenseRevocationService service;

    @Operation(
            summary = "Check whether a PeerBanHelper license was revoked",
            description = "Checks a PeerBanHelper license against the revocation registry using identifying field digests. Send hashes of "
                    + "UTF-8 field values. Include licenseTo and the other supported fields present in the license. For version 1 "
                    + "licenses, omit orderId, paymentOrderId, paymentGateway and sku, and use the digest for afdian when type is "
                    + "absent. A missing licenseTo, malformed digest, or unknown fingerprint returns revoked=false.",
            parameters = {
                    @Parameter(
                        name = "licenseTo",
                        in = ParameterIn.QUERY,
                        description = "Lowercase SHA-256 hex digest of the license field licenseTo.",
                        required = true,
                        schema = @Schema(type = "string", pattern = "^[0-9a-f]{64}$"),
                        example = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
                    @Parameter(
                        name = "description",
                        in = ParameterIn.QUERY,
                        description = "Lowercase SHA-256 hex digest of the license field description.",
                        schema = @Schema(type = "string", pattern = "^[0-9a-f]{64}$"),
                        example = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
                    @Parameter(
                        name = "orderId",
                        in = ParameterIn.QUERY,
                        description = "Lowercase SHA-256 hex digest of the license field orderId.",
                        schema = @Schema(type = "string", pattern = "^[0-9a-f]{64}$"),
                        example = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
                    @Parameter(
                        name = "paymentOrderId",
                        in = ParameterIn.QUERY,
                        description = "Lowercase SHA-256 hex digest of the license field paymentOrderId.",
                        schema = @Schema(type = "string", pattern = "^[0-9a-f]{64}$"),
                        example = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
                    @Parameter(
                        name = "paymentGateway",
                        in = ParameterIn.QUERY,
                        description = "Lowercase SHA-256 hex digest of the license field paymentGateway.",
                        schema = @Schema(type = "string", pattern = "^[0-9a-f]{64}$"),
                        example = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
                    @Parameter(
                        name = "sku",
                        in = ParameterIn.QUERY,
                        description = "Lowercase SHA-256 hex digest of the license field sku.",
                        schema = @Schema(type = "string", pattern = "^[0-9a-f]{64}$"),
                        example = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
                    @Parameter(
                        name = "source",
                        in = ParameterIn.QUERY,
                        description = "Lowercase SHA-256 hex digest of the license field source.",
                        schema = @Schema(type = "string", pattern = "^[0-9a-f]{64}$"),
                        example = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"),
                    @Parameter(
                        name = "type",
                        in = ParameterIn.QUERY,
                        description = "Lowercase SHA-256 hex digest of the license field type.",
                        schema = @Schema(type = "string", pattern = "^[0-9a-f]{64}$"),
                        example = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef")
            })
    @ApiResponse(
            responseCode = "200",
            description = "The revocation lookup result.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = RevocationCheck.class),
                examples = @ExampleObject(value = "{\"revoked\": false}")))
    @GetMapping("/peerbanhelper/v1/licenses/checkRevoke")
    public Map<String, Boolean> check(@Parameter(hidden = true) @RequestParam Map<String, String> params) {
        return Map.of("revoked", service.check(params));
    }

    public record RevocationCheck(
            @Schema(description = "True when the combined field digests match a revoked license.",
                    requiredMode = Schema.RequiredMode.REQUIRED) boolean revoked
    ) {
    }
}
