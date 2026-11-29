package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

public final class AfdianPublicModels {
    private AfdianPublicModels() {
    }

    public record BindRequest(
            @Schema(description = "Order number of a completed Afdian transaction. Surrounding whitespace is removed before validation.",
                    minLength = 4, maxLength = 128, pattern = "[A-Za-z0-9_-]+", requiredMode = Schema.RequiredMode.REQUIRED)
            String orderNo
    ) {
    }

    public record DonationView(
            String outTradeNo,
            String planId,
            String planTitle,
            String type,
            String amount,
            String status,
            boolean remotePresent,
            String remark,
            OffsetDateTime createdAt
    ) {
    }

    public record BindingView(
            boolean configured,
            boolean bound,
            String afdianUserId,
            String afdianName,
            String afdianAvatar,
            OffsetDateTime boundAt,
            OffsetDateTime lastSyncedAt,
            String totalAmount,
            long transactionCount,
            List<DonationView> donations
    ) {
    }

    public record LicenseView(
            String licenseId,
            String sourceType,
            String sourceOrderNo,
            String planId,
            String consumedAmount,
            String licenseKey,
            OffsetDateTime issuedAt,
            OffsetDateTime startAt,
            OffsetDateTime expireAt,
            OffsetDateTime revokedAt,
            String revokedReason
    ) {
    }

    public record LicenseAvailabilityView(
            @Schema(description = "Whether the instance can sign and issue PeerBanHelper licenses.")
            boolean configured,
            @Schema(description = "Count of eligible, unused product purchases that each grant one license.")
            int availableProductLicenses,
            @Schema(description = "Count of available licenses funded by accumulated donations.")
            int availableDonationLicenses,
            @Schema(description = "Total number of unused license slots from purchases and donations.")
            int totalAvailable,
            @Schema(description = "Required donation amount per license, in baseCurrency as a decimal string.")
            String donationLicenseAmount,
            @Schema(description = "Currency code used when evaluating eligible donations.")
            String baseCurrency,
            @Schema(description = "Configured validity period for newly issued licenses, in years.")
            int validYears,
            @Schema(description = "PeerBanHelper licenses already issued to the current account.")
            List<LicenseView> licenses,
            @Schema(description = "Whether historical membership records require review.")
            boolean historicalReviewRequired
    ) {
    }
}
