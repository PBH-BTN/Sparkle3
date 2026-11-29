package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

public final class MemberPlatformPublicModels {
    private MemberPlatformPublicModels() {
    }

    public record BindRequest(
            @Schema(description = "Completed transaction proof. Supply an order, receipt or account identifier accepted by the selected provider. Surrounding whitespace is removed.",
                    minLength = 3, maxLength = 255, requiredMode = Schema.RequiredMode.REQUIRED)
            String proof
    ) {
    }

    public record TransactionView(
            @Schema(description = "Identifier assigned to the transaction by the provider.")
            String transactionId,
            @Schema(description = "Transaction category recorded from the provider.")
            String type,
            @Schema(description = "Provider product code, when associated with a product.")
            String sku,
            @Schema(description = "Display name of the purchased product, when available.")
            String productName,
            @Schema(description = "Amount in the original transaction currency, as a decimal string.")
            String amount,
            @Schema(description = "Currency code of the original transaction.")
            String currency,
            @Schema(description = "Amount normalized to Chinese yuan, as a decimal string.")
            String amountCny,
            @Schema(description = "Amount in the configured base currency, as a decimal string.")
            String amountBase,
            @Schema(description = "Currency code used for the normalized base amount or total.")
            String baseCurrency,
            @Schema(description = "Latest known transaction status.")
            String status,
            @Schema(description = "Whether the provider still reports the transaction.")
            boolean remotePresent,
            @Schema(description = "When the transaction occurred, with its UTC offset.")
            OffsetDateTime occurredAt
    ) {
    }

    public record ProviderBindingView(
            @Schema(description = "Whether the deployment has configured this provider.")
            boolean configured,
            @Schema(description = "Whether the current Sparkle account is linked to this provider.")
            boolean bound,
            @Schema(description = "Membership provider identifier used in API paths.")
            String provider,
            @Schema(description = "Identifier of the linked account assigned by the provider.")
            String externalUserId,
            @Schema(description = "Display name reported by the linked provider account.")
            String externalUserName,
            @Schema(description = "Avatar URL reported by the linked provider account.")
            String externalUserAvatar,
            @Schema(description = "Stored identifier used to establish the provider binding.")
            String proof,
            @Schema(description = "When the account was linked to the provider.")
            OffsetDateTime boundAt,
            @Schema(description = "When Sparkle last synchronized the binding.")
            OffsetDateTime lastSyncedAt,
            @Schema(description = "Most recent provider synchronization error, if available.")
            String lastError,
            @Schema(description = "Recorded total in Chinese yuan, as a decimal string.")
            String totalCny,
            @Schema(description = "Recorded total in the configured base currency, as a decimal string.")
            String totalBase,
            @Schema(description = "Currency code used for the normalized base amount or total.")
            String baseCurrency,
            @Schema(description = "Number of donation transactions returned for this binding.")
            long donationCount,
            @Schema(description = "Number of product transactions returned for this binding.")
            long productCount,
            @Schema(description = "Number of binding transactions returned for this binding.")
            long bindingCount,
            @Schema(description = "Transactions associated with the linked provider account.")
            List<TransactionView> transactions
    ) {
    }
}
