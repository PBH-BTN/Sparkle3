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
            @Schema(description = "Out Trade No.")
            String outTradeNo,
            @Schema(description = "Plan Id.")
            String planId,
            @Schema(description = "Plan Title.")
            String planTitle,
            @Schema(description = "Type.")
            String type,
            @Schema(description = "Amount.")
            String amount,
            @Schema(description = "Status.")
            String status,
            @Schema(description = "Remote Present.")
            boolean remotePresent,
            @Schema(description = "Remark.")
            String remark,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt
    ) {
    }

    public record BindingView(
            @Schema(description = "Configured.")
            boolean configured,
            @Schema(description = "Bound.")
            boolean bound,
            @Schema(description = "Afdian User Id.")
            String afdianUserId,
            @Schema(description = "Afdian Name.")
            String afdianName,
            @Schema(description = "Afdian Avatar.")
            String afdianAvatar,
            @Schema(description = "Bound At as an ISO 8601 date-time.")
            OffsetDateTime boundAt,
            @Schema(description = "Last Synced At as an ISO 8601 date-time.")
            OffsetDateTime lastSyncedAt,
            @Schema(description = "Total Amount.")
            String totalAmount,
            @Schema(description = "Transaction Count.")
            long transactionCount,
            @Schema(description = "Donations.")
            List<DonationView> donations
    ) {
    }

    public record LicenseView(
            @Schema(description = "License Id.")
            String licenseId,
            @Schema(description = "Source Type.")
            String sourceType,
            @Schema(description = "Source Order No.")
            String sourceOrderNo,
            @Schema(description = "Plan Id.")
            String planId,
            @Schema(description = "Consumed Amount.")
            String consumedAmount,
            @Schema(description = "License Key.")
            String licenseKey,
            @Schema(description = "Issued At as an ISO 8601 date-time.")
            OffsetDateTime issuedAt,
            @Schema(description = "Start At as an ISO 8601 date-time.")
            OffsetDateTime startAt,
            @Schema(description = "Expire At as an ISO 8601 date-time.")
            OffsetDateTime expireAt,
            @Schema(description = "Revoked At as an ISO 8601 date-time.")
            OffsetDateTime revokedAt,
            @Schema(description = "Revoked Reason.")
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
