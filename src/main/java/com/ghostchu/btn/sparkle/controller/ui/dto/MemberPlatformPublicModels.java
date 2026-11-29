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
            String transactionId,
            String type,
            String sku,
            String productName,
            String amount,
            String currency,
            String amountCny,
            String amountBase,
            String baseCurrency,
            String status,
            boolean remotePresent,
            OffsetDateTime occurredAt
    ) {
    }

    public record ProviderBindingView(
            boolean configured,
            boolean bound,
            String provider,
            String externalUserId,
            String externalUserName,
            String externalUserAvatar,
            String proof,
            OffsetDateTime boundAt,
            OffsetDateTime lastSyncedAt,
            String lastError,
            String totalCny,
            String totalBase,
            String baseCurrency,
            long donationCount,
            long productCount,
            long bindingCount,
            List<TransactionView> transactions
    ) {
    }
}
