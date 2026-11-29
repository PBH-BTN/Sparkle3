package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.ui.dto.AfdianPublicModels.BindRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.AfdianPublicModels.BindingView;
import com.ghostchu.btn.sparkle.controller.ui.dto.AfdianPublicModels.LicenseAvailabilityView;
import com.ghostchu.btn.sparkle.controller.ui.dto.AfdianPublicModels.LicenseView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AfdianIntegrationService;
import com.ghostchu.btn.sparkle.service.PbhLicenseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.MEMBERSHIPS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;

@RestController
@Tag(name = "Afdian account binding and licenses")
@RequestMapping("/api/ui/afdian")
@RequiredArgsConstructor
public class AfdianApiController {
    private final AfdianIntegrationService afdianService;
    private final PbhLicenseService licenseService;

    @GetMapping
    @Operation(summary = "Read the Afdian binding",
        description = "Returns configuration readiness and binding status, including the linked Afdian identity and donation information when the caller has a binding.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public BindingView binding(@AuthenticationPrincipal SparkleUserDetails principal) {
        return afdianService.bindingForUser(userId(principal));
    }

    @AuditWrite(module = MEMBERSHIPS, operation = CREATE, independent = true)
    @PostMapping("/bind")
    @Operation(summary = "Bind an Afdian account",
        description = "Links the sponsor account from a completed Afdian order to the caller. The order number must contain 4–128 ASCII letters, digits, underscores or hyphens after trimming.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The order number is invalid or the order is unpaid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "No Afdian order matches the proof.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "This Sparkle account already has an Afdian binding or the Afdian account belongs to another user.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "Afdian could not provide a valid sponsor account or order response.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503", description = "The Afdian integration is unavailable.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public BindingView bind(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = BindRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "orderNo": "202601011234567890"
                        }
                        """)
                    }))
            @RequestBody BindRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return afdianService.bind(
                userId(principal),
                request == null ? null : request.orderNo()
        );
    }

    @AuditWrite(module = MEMBERSHIPS, operation = DELETE, independent = true)
    @DeleteMapping
    @Operation(summary = "Remove the Afdian binding",
        description = "Removes the caller's Afdian membership binding. Previously issued licenses remain stored.")
    @ApiResponse(responseCode = "200", description = "OK",
        content = @Content)
    @ApiResponse(responseCode = "404", description = "The account has no Afdian binding.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void unbind(@AuthenticationPrincipal SparkleUserDetails principal)
            throws BusinessException {
        afdianService.unbind(userId(principal));
    }

    @GetMapping("/licenses")
    @Operation(summary = "List PeerBanHelper licenses and available slots",
        description = "Returns licenses already issued to the caller, the configured donation threshold, and remaining license slots.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public LicenseAvailabilityView licenses(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return licenseService.availability(userId(principal));
    }

    @AuditWrite(module = MEMBERSHIPS, operation = CREATE, independent = true)
    @PostMapping("/licenses")
    @Operation(summary = "Generate a PeerBanHelper license",
        description = "Consumes an eligible donation slot and issues a PeerBanHelper license for the caller.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "The account is unavailable, or the browser CSRF token is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "No membership binding or unused license slot is available, or a concurrent request consumed the order.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503", description = "License signing has not been configured.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public LicenseView generateLicense(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return licenseService.generate(userId(principal));
    }

    private long userId(SparkleUserDetails principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return principal.getUserId();
    }
}
