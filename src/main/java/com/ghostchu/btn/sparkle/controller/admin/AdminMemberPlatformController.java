package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.constants.MemberPlatform;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformModels.LicenseSettingsUpdateRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformModels.LicenseSettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformModels.ProviderUpdateRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformModels.ProviderView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformModels.SettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformModels.SyncOutcome;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformModels.SupporterSettings;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformAdminModels.LicensePage;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformAdminModels.ReconciliationView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MemberPlatformAdminModels.TransactionPage;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AfdianSettingsService;
import com.ghostchu.btn.sparkle.service.ExchangeRateService;
import com.ghostchu.btn.sparkle.service.MemberPlatformService;
import com.ghostchu.btn.sparkle.service.MemberPlatformAdminService;
import com.ghostchu.btn.sparkle.service.PbhLicenseService;
import com.ghostchu.btn.sparkle.service.SupporterRoleService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.OffsetDateTime;
import java.util.Map;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.MEMBERSHIPS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/memberships")
@RequiredArgsConstructor
public class AdminMemberPlatformController {
    private final MemberPlatformService memberPlatformService;
    private final MemberPlatformAdminService memberPlatformAdminService;
    private final ExchangeRateService exchangeRateService;
    private final AfdianSettingsService afdianSettingsService;
    private final PbhLicenseService licenseService;
    private final SupporterRoleService supporterRoleService;

    @GetMapping
    @Operation(summary = "Read membership provider settings",
            description = "Returns member platform settings and credential-presence indicators.")
    @ApiResponse(responseCode = "200", description = "Configured providers and shared membership settings.",
            useReturnTypeSchema = true)
    public SettingsView settings() {
        return memberPlatformService.settings();
    }

    @GetMapping("/supporter")
    @Operation(summary = "Read the supporter threshold",
            description = "Returns the contribution threshold for earning the supporter role, as a decimal CNY amount.")
    @ApiResponse(responseCode = "200", description = "Current supporter threshold in CNY.",
            useReturnTypeSchema = true)
    public SupporterSettings supporterSettings() {
        return new SupporterSettings(supporterRoleService.threshold().toPlainString());
    }

    @AuditWrite(module = MEMBERSHIPS, operation = UPDATE)
    @PutMapping("/supporter")
    @Operation(summary = "Update the supporter threshold",
            description = "Updates the contribution threshold used for supporter role eligibility.")
    @ApiResponse(responseCode = "200", description = "Effective supporter threshold in CNY.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The CNY amount is missing, out of range or has more than two fractional digits.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public SupporterSettings updateSupporterSettings(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "thresholdCny": "100.00"
                    }
                    """)))
            @RequestBody SupporterSettings request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        supporterRoleService.updateThreshold(request.thresholdCny(), principal == null ? null : principal.getUserId());
        return supporterSettings();
    }

    @GetMapping("/license")
    @Operation(summary = "Read license issuance settings",
            description = "Returns the base currency, qualifying donation amount, license validity period and whether a signing "
                    + "key is configured.")
    @ApiResponse(responseCode = "200", description = "Current licensing rules and whether a signing key is configured.",
            useReturnTypeSchema = true)
    public LicenseSettingsView licenseSettings() {
        return new LicenseSettingsView(
                afdianSettingsService.donationLicenseAmount().toPlainString(),
                afdianSettingsService.licenseValidYears(),
                afdianSettingsService.licensePrivateKeyConfigured(),
                exchangeRateService.baseCurrency()
        );
    }

    @AuditWrite(module = MEMBERSHIPS, operation = UPDATE)
    @PutMapping("/license")
    @Operation(summary = "Update license issuance settings",
            description = "Updates the donation threshold, validity period and optional license signing key.")
    @ApiResponse(responseCode = "200", description = "Updated licensing rules and signing-key configuration status.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The donation amount must be greater than zero and at most 1000000. The validity period or "
            + "signing key may also be invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public LicenseSettingsView updateLicense(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "donationLicenseAmount": "50.00",
                      "validYears": 5,
                      "clearPrivateKey": false
                    }
                    """)))
            @RequestBody LicenseSettingsUpdateRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (request == null) {
            throw new BusinessException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "License settings are required"
            );
        }
        afdianSettingsService.updateLicense(
                request.donationLicenseAmount(),
                request.validYears(),
                request.privateKey(),
                Boolean.TRUE.equals(request.clearPrivateKey()),
                principal == null ? null : principal.getUserId()
        );
        return licenseSettings();
    }

    @AuditWrite(module = MEMBERSHIPS, operation = UPDATE)
    @PutMapping("/{provider}")
    @Operation(summary = "Update a membership provider",
            description = "Updates the selected member platform, including its currency, fallback exchange rate and supported "
                    + "credentials.")
    @ApiResponse(responseCode = "200", description = "Updated provider settings.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The provider or a supplied setting is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ProviderView update(
            @Parameter(name = "provider", in = ParameterIn.PATH, required = true,
                description = "Case-insensitive membership provider key. Known keys are AFDIAN, PATREON, KOFI, "
                        + "MIANBAODUO, LIANDONG.")
            @PathVariable String provider,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "enabled": true,
                      "accountId": "example-creator-id",
                      "currency": "CNY",
                      "exchangeRate": "1.00",
                      "clearAccessToken": false,
                      "clearWebhookToken": false
                    }
                    """)))
            @RequestBody ProviderUpdateRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        MemberPlatform platform = memberPlatformService.parseProvider(provider);
        return memberPlatformService.update(
                platform,
                request,
                principal == null ? null : principal.getUserId()
        );
    }

    @AuditWrite(module = MEMBERSHIPS, operation = UPDATE)
    @PutMapping("/currency")
    @Operation(summary = "Update membership exchange rates",
            description = "Updates the base currency, refreshes exchange rates and recalculates transaction amounts.")
    @ApiResponse(responseCode = "200", description = "Updated currency settings and the number of transactions recalculated.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = CurrencyUpdateResult.class)))
    @ApiResponse(responseCode = "400", description = "The currency code or exchange rate URL template is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "The exchange rate provider could not be reached or returned unusable rates.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public Map<String, Object> updateCurrency(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "baseCurrency": "CNY",
                      "exchangeRateApiUrl": "https://open.er-api.com/v6/latest/{currency}"
                    }
                    """)))
            @RequestBody CurrencyUpdateRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        int recalculatedTransactions = memberPlatformService.updateSettlementSettings(
                request.baseCurrency(),
                request.exchangeRateApiUrl(),
                request.donationLicenseAmount(),
                principal == null ? null : principal.getUserId()
        );
        return Map.of(
                "baseCurrency", exchangeRateService.baseCurrency(),
                "exchangeRateApiUrl", exchangeRateService.apiUrl(),
                "recalculatedTransactions", recalculatedTransactions
        );
    }

    @AuditWrite(module = MEMBERSHIPS, operation = EXECUTE)
    @PostMapping("/sync")
    @Operation(summary = "Synchronize membership providers",
            description = "Synchronizes configured membership providers that offer a history API. The count includes successful "
                    + "providers.")
    @ApiResponse(responseCode = "200", description = "Number of providers synchronized.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProviderSyncResult.class)))
    public Map<String, Object> sync() {
        return Map.of("synchronizedProviders", memberPlatformService.syncAll());
    }

    @AuditWrite(module = MEMBERSHIPS, operation = EXECUTE)
    @PostMapping("/{provider}/sync")
    @Operation(summary = "Synchronize one membership provider",
            description = "Synchronizes the selected provider's historical transactions and reports the local and remote record "
                    + "counts.")
    @ApiResponse(responseCode = "200", description = "Synchronization result for the selected provider.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The provider key is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The selected provider has no history API, or its synchronization is already running.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "The history provider failed to return usable data.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503", description = "The provider's API settings or credentials are not configured.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public SyncOutcome syncProvider(
            @Parameter(name = "provider", in = ParameterIn.PATH, required = true,
                description = "Case-insensitive membership provider key. Known keys are AFDIAN, PATREON, KOFI, "
                        + "MIANBAODUO, LIANDONG.")
            @PathVariable String provider
    )
            throws BusinessException {
        return memberPlatformService.syncProvider(
                memberPlatformService.parseProvider(provider)
        );
    }

    @GetMapping("/transactions")
    @Operation(summary = "List membership transactions",
            description = "Returns transaction ledger entries filtered by provider, keyword, type, status, remote presence and "
                    + "occurrence date range.")
    @ApiResponse(responseCode = "200", description = "Page of transactions matching the supplied filters.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The provider or transaction type is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public TransactionPage transactions(
            @Parameter(name = "provider", in = ParameterIn.QUERY,
                description = "Case-insensitive membership provider key. Known keys are AFDIAN, PATREON, KOFI, "
                        + "MIANBAODUO, LIANDONG.")
            @RequestParam(required = false) String provider,
            @Parameter(name = "keyword", in = ParameterIn.QUERY,
                description = "Matches external transaction IDs, external account IDs or names, SKU, or product name.")
            @RequestParam(required = false) String keyword,
            @Parameter(name = "type", in = ParameterIn.QUERY,
                description = "Optional transaction kind. Supported values are PRODUCT and DONATION.")
            @RequestParam(required = false) String type,
            @Parameter(name = "status", in = ParameterIn.QUERY,
                description = "Exact transaction status recorded by the membership ledger.")
            @RequestParam(required = false) String status,
            @Parameter(name = "remotePresent", in = ParameterIn.QUERY,
                description = "Filter by whether the transaction is present at the remote platform.")
            @RequestParam(required = false) Boolean remotePresent,
            @Parameter(name = "occurredFrom", in = ParameterIn.QUERY,
                description = "Inclusive lower bound on transaction occurrence time.",
                schema = @Schema(format = "date-time"))
            @RequestParam(required = false) OffsetDateTime occurredFrom,
            @Parameter(name = "occurredTo", in = ParameterIn.QUERY,
                description = "Inclusive upper bound on transaction occurrence time.",
                schema = @Schema(format = "date-time"))
            @RequestParam(required = false) OffsetDateTime occurredTo,
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") int size
    ) throws BusinessException {
        return memberPlatformAdminService.transactions(
                provider,
                keyword,
                type,
                status,
                remotePresent,
                occurredFrom,
                occurredTo,
                page,
                size
        );
    }

    @GetMapping("/reconciliation")
    @Operation(summary = "Inspect membership reconciliation",
            description = "Returns recent synchronization runs and reconciliation audit events, optionally filtered by "
                    + "provider.")
    @ApiResponse(responseCode = "200", description = "Recent provider synchronization runs and reconciliation audit events.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The provider filter is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ReconciliationView reconciliation(
            @Parameter(name = "provider", in = ParameterIn.QUERY,
                description = "Case-insensitive membership provider key. Known keys are AFDIAN, PATREON, KOFI, "
                        + "MIANBAODUO, LIANDONG.")
            @RequestParam(required = false) String provider,
            @Parameter(name = "limit", in = ParameterIn.QUERY,
                description = "Requested count for each result list. The effective limit is between 1 and 200.")
            @RequestParam(defaultValue = "50") int limit
    ) throws BusinessException {
        return memberPlatformAdminService.reconciliation(provider, limit);
    }

    @GetMapping("/licenses")
    @Operation(summary = "List issued membership licenses",
            description = "Lists issued licenses for administrative review by account, provider, keyword, status or source "
                    + "type.")
    @ApiResponse(responseCode = "200", description = "Page of issued licenses matching the supplied filters.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The account ID, provider, source type, or license status is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public LicensePage licenses(
            @Parameter(name = "btnUserId", in = ParameterIn.QUERY,
                description = "Positive Sparkle account ID, including imported licenses later linked to that account.")
            @RequestParam(required = false) Long btnUserId,
            @Parameter(name = "provider", in = ParameterIn.QUERY,
                description = "Case-insensitive membership provider key. Known keys are AFDIAN, PATREON, KOFI, "
                        + "MIANBAODUO, LIANDONG.")
            @RequestParam(required = false) String provider,
            @Parameter(name = "keyword", in = ParameterIn.QUERY,
                description = "Matches a license UUID, source order number, external account ID, plan ID, or Sparkle "
                        + "account ID.")
            @RequestParam(required = false) String keyword,
            @Parameter(name = "status", in = ParameterIn.QUERY,
                description = "Optional license state. Supported values are ALL, ACTIVE, EXPIRED, and REVOKED.")
            @RequestParam(required = false) String status,
            @Parameter(name = "sourceType", in = ParameterIn.QUERY,
                description = "Optional issuance source. Supported values are PRODUCT and DONATION.")
            @RequestParam(required = false) String sourceType,
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") int size
    ) throws BusinessException {
        return licenseService.adminLicenses(
                keyword,
                btnUserId,
                provider,
                sourceType,
                status,
                page,
                size
        );
    }

    public record CurrencyUpdateRequest(
            @Schema(description = "Base currency for membership totals. Letters are normalized to uppercase.",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "CNY")
            String baseCurrency,
            @Schema(description = "HTTP(S) URL template containing the {currency} placeholder.",
                    requiredMode = Schema.RequiredMode.REQUIRED, format = "uri-template")
            String exchangeRateApiUrl,
            @Schema(description = "Donation license threshold in the new base currency. Required when changing currency.")
            String donationLicenseAmount
    ) {
    }

    @Schema(description = "Updated currency settings and transaction recalculation count.",
            requiredProperties = {"baseCurrency", "exchangeRateApiUrl", "recalculatedTransactions"})
    public record CurrencyUpdateResult(
            @Schema(description = "Selected base currency code.", example = "CNY")
            String baseCurrency,
            @Schema(description = "The configured exchange-rate URL template with a {currency} placeholder.",
                    format = "uri-template", example = "https://open.er-api.com/v6/latest/{currency}")
            String exchangeRateApiUrl,
            @Schema(description = "Number of recalculated transactions.", minimum = "0")
            int recalculatedTransactions
    ) {
    }

    public record ProviderSyncResult(
            @Schema(description = "Number of providers synchronized successfully.",
                    minimum = "0", requiredMode = Schema.RequiredMode.REQUIRED)
            int synchronizedProviders
    ) {
    }
}
