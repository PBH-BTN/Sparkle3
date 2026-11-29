package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.constants.MemberPlatform;
import com.ghostchu.btn.sparkle.controller.ui.dto.AfdianPublicModels.LicenseAvailabilityView;
import com.ghostchu.btn.sparkle.controller.ui.dto.AfdianPublicModels.LicenseView;
import com.ghostchu.btn.sparkle.controller.ui.dto.MemberPlatformPublicModels.BindRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.MemberPlatformPublicModels.ProviderBindingView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AfdianIntegrationService;
import com.ghostchu.btn.sparkle.service.MemberPlatformService;
import com.ghostchu.btn.sparkle.service.PbhLicenseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.MEMBERSHIPS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;

@RestController
@Tag(name = "Membership bindings and licenses")
@RequestMapping("/api/ui/memberships")
@RequiredArgsConstructor
public class MemberPlatformApiController {
    private final MemberPlatformService memberPlatformService;
    private final AfdianIntegrationService afdianIntegrationService;
    private final PbhLicenseService licenseService;

    @GetMapping
    @Operation(summary = "List membership bindings and licenses",
        description = "Returns configured membership providers and the current account's binding and support status for each provider.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public List<ProviderBindingView> list(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return memberPlatformService.userProviders(userId(principal));
    }

    @AuditWrite(module = MEMBERSHIPS, operation = CREATE, independent = true)
    @PostMapping("/{provider}/bind")
    @Operation(summary = "Bind a membership provider account",
        description = "Uses a provider-specific order, receipt or account identifier to link a membership provider to the current account.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The provider, proof or payment state is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "No provider transaction matches the proof.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The provider account or Sparkle account already has a conflicting binding, or a provider sync is busy.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "The provider could not return a valid verification response.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503", description = "This provider integration is unavailable.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ProviderBindingView bind(
            @Parameter(name = "provider", in = ParameterIn.PATH,
                description = "Case-insensitive provider key. Supported bindings are AFDIAN, PATREON, KOFI and MIANBAODUO.",
                required = true,
                schema = @Schema(type = "string"))
            @PathVariable String provider,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = BindRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "proof": "202601011234567890"
                        }
                        """)
                    }))
            @RequestBody BindRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        MemberPlatform platform = memberPlatformService.parseProvider(provider);
        long userId = userId(principal);
        if (platform == MemberPlatform.AFDIAN) {
            afdianIntegrationService.bind(
                    userId,
                    request == null ? null : request.proof()
            );
            return memberPlatformService.bindingView(userId, platform, false);
        }
        return memberPlatformService.bind(
                userId,
                platform,
                request == null ? null : request.proof()
        );
    }

    @AuditWrite(module = MEMBERSHIPS, operation = DELETE, independent = true)
    @DeleteMapping("/{provider}")
    @Operation(summary = "Remove a membership provider binding",
        description = "Disconnects the selected membership provider from the current account.")
    @ApiResponse(responseCode = "200", description = "OK",
        content = @Content)
    @ApiResponse(responseCode = "400", description = "The provider is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The account has no binding for the selected provider.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void unbind(
            @Parameter(name = "provider", in = ParameterIn.PATH,
                description = "Case-insensitive provider key. Supported bindings are AFDIAN, PATREON, KOFI and MIANBAODUO.",
                required = true,
                schema = @Schema(type = "string"))
            @PathVariable String provider,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        MemberPlatform platform = memberPlatformService.parseProvider(provider);
        if (platform == MemberPlatform.AFDIAN) {
            afdianIntegrationService.unbind(userId(principal));
            return;
        }
        memberPlatformService.unbind(userId(principal), platform);
    }

    @GetMapping("/licenses")
    @Operation(summary = "List PeerBanHelper licenses and available slots",
        description = "Returns issued PeerBanHelper licenses, the donation threshold, and available license slots for the caller.")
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
        description = "Consumes an eligible provider donation slot and issues a PeerBanHelper license.")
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
