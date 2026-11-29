package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class MemberPlatformModels {
    public record SupporterSettings(
            @Schema(description = "Decimal CNY amount from 0 to 1000000000 with at most two fractional digits.", requiredMode = Schema.RequiredMode.REQUIRED)
            String thresholdCny
        ) {
    }

    private MemberPlatformModels() {
    }

    /**
     * Provider settings. Only the credential fields used by that provider are
     * read; the rest stay untouched.
     */
    public record ProviderUpdateRequest(
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Account Id.")
            String accountId,
            @Schema(description = "Access Token.")
            String accessToken,
            @Schema(description = "Clear Access Token.")
            Boolean clearAccessToken,
            @Schema(description = "Webhook Token.")
            String webhookToken,
            @Schema(description = "Clear Webhook Token.")
            Boolean clearWebhookToken,
            @Schema(description = "Currency.")
            String currency,
            @Schema(description = "Positive fallback exchange rate as a decimal string. The default is 1.")
            String exchangeRate
    ) {
    }

    public record ProviderView(
            @Schema(description = "Provider.")
            String provider,
            @Schema(description = "Supported.")
            boolean supported,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "History Sync.")
            boolean historySync,
            @Schema(description = "Webhook.")
            boolean webhook,
            @Schema(description = "Documentation Url.")
            String documentationUrl,
            @Schema(description = "Config Fields.")
            List<String> configFields,
            @Schema(description = "Account Id.")
            String accountId,
            @Schema(description = "Access Token Configured.")
            boolean accessTokenConfigured,
            @Schema(description = "Webhook Token Configured.")
            boolean webhookTokenConfigured,
            @Schema(description = "Ready.")
            boolean ready,
            @Schema(description = "Currency.")
            String currency,
            @Schema(description = "Exchange Rate.")
            String exchangeRate,
            @Schema(description = "Binding Count.")
            long bindingCount,
            @Schema(description = "Transaction Count.")
            long transactionCount,
            @Schema(description = "Last Synced At as an ISO 8601 date-time.")
            OffsetDateTime lastSyncedAt,
            @Schema(description = "Last Run Status.")
            String lastRunStatus,
            @Schema(description = "Last Run At as an ISO 8601 date-time.")
            OffsetDateTime lastRunAt,
            @Schema(description = "Last Run Error.")
            String lastRunError
    ) {
    }

    public record SettingsView(
            @Schema(description = "Providers.")
            List<ProviderView> providers,
            @Schema(description = "Base Currency.")
            String baseCurrency,
            @Schema(description = "Exchange Rate Api Url.")
            String exchangeRateApiUrl
    ) {
    }

    public record SyncOutcome(
            @Schema(description = "Provider.")
            String provider,
            @Schema(description = "Success.")
            boolean success,
            @Schema(description = "Records.")
            int records,
            @Schema(description = "Remote Count.")
            int remoteCount,
            @Schema(description = "Message.")
            String message
    ) {
    }

    public record LicenseSettingsView(
            @Schema(description = "Donation License Amount.")
            String donationLicenseAmount,
            @Schema(description = "Valid Years.")
            int validYears,
            @Schema(description = "Private Key Configured.")
            boolean privateKeyConfigured,
            @Schema(description = "Base Currency.")
            String baseCurrency
    ) {
    }

    public record LicenseSettingsUpdateRequest(
            @Schema(description = "Minimum qualifying donation in the base currency, encoded as a decimal string.", requiredMode = Schema.RequiredMode.REQUIRED)
            String donationLicenseAmount,
            @Schema(description = "Validity period for newly issued licenses, from 1 to 1000 years.", requiredMode = Schema.RequiredMode.REQUIRED)
            int validYears,
            @Schema(description = "Optional replacement signing key.")
            String privateKey,
            @Schema(description = "True removes the configured signing key.")
            Boolean clearPrivateKey
    ) {
    }
}
