package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AfdianModels {
    private AfdianModels() {
    }

    public record SettingsUpdateRequest(
            @Schema(description = "Afdian creator account identifier, up to 128 characters after trimming.")
            String userId,
            @Schema(description = "Optional replacement Afdian token, up to 4096 characters after trimming. Blank preserves the current token unless clearToken is true.")
            String accessToken,
            @Schema(description = "True removes the saved Afdian token.")
            Boolean clearToken,
            @Schema(description = "Optional replacement webhook secret query parameter value, up to 512 characters after trimming without whitespace. Blank preserves the current secret unless clearWebhookSecret is true.")
            String webhookSecret,
            @Schema(description = "True removes the saved Afdian webhook secret.")
            Boolean clearWebhookSecret,
            @Schema(description = "Afdian HTTP or HTTPS API base URL with no query or fragment.", requiredMode = Schema.RequiredMode.REQUIRED)
            String apiBaseUrl,
            @Schema(description = "Whether automatic Afdian order synchronization runs.")
            boolean syncEnabled
    ) {
    }

    public record BindingView(
            @Schema(description = "Btn User Id.")
            long btnUserId,
            @Schema(description = "Btn Nickname.")
            String btnNickname,
            @Schema(description = "Afdian User Id.")
            String afdianUserId,
            @Schema(description = "Afdian Name.")
            String afdianName,
            @Schema(description = "Afdian Avatar.")
            String afdianAvatar,
            @Schema(description = "Bound Order No.")
            String boundOrderNo,
            @Schema(description = "Bound At as an ISO 8601 date-time.")
            OffsetDateTime boundAt,
            @Schema(description = "Last Synced At as an ISO 8601 date-time.")
            OffsetDateTime lastSyncedAt,
            @Schema(description = "Last Error.")
            String lastError,
            @Schema(description = "Total Amount.")
            String totalAmount,
            @Schema(description = "Donation Count.")
            long donationCount
    ) {
    }

    public record DonationView(
            @Schema(description = "Out Trade No.")
            String outTradeNo,
            @Schema(description = "Afdian User Id.")
            String afdianUserId,
            @Schema(description = "Afdian User Name.")
            String afdianUserName,
            @Schema(description = "Plan Id.")
            String planId,
            @Schema(description = "Plan Title.")
            String planTitle,
            @Schema(description = "Total Amount.")
            String totalAmount,
            @Schema(description = "Show Amount.")
            String showAmount,
            @Schema(description = "Status.")
            int status,
            @Schema(description = "Remark.")
            String remark,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "Synced At as an ISO 8601 date-time.")
            OffsetDateTime syncedAt
    ) {
    }

    public record SettingsView(
            @Schema(description = "User Id.")
            String userId,
            @Schema(description = "Token Configured.")
            boolean tokenConfigured,
            @Schema(description = "Whether the Afdian webhook secret query parameter is configured.")
            boolean webhookSecretConfigured,
            @Schema(description = "Configured.")
            boolean configured,
            @Schema(description = "Api Base Url.")
            String apiBaseUrl,
            @Schema(description = "Sync Enabled.")
            boolean syncEnabled,
            @Schema(description = "Base Currency.")
            String baseCurrency,
            @Schema(description = "Last Synced At as an ISO 8601 date-time.")
            OffsetDateTime lastSyncedAt,
            @Schema(description = "Bindings.")
            List<BindingView> bindings,
            @Schema(description = "Recent Donations.")
            List<DonationView> recentDonations,
            @Schema(description = "Recent Licenses.")
            List<LicenseView> recentLicenses
    ) {
    }

    public record LicenseView(
            @Schema(description = "License Id.")
            String licenseId,
            @Schema(description = "Btn User Id.")
            Long btnUserId,
            @Schema(description = "Btn Nickname.")
            String btnNickname,
            @Schema(description = "Afdian User Id.")
            String afdianUserId,
            @Schema(description = "Source Type.")
            String sourceType,
            @Schema(description = "Source Order No.")
            String sourceOrderNo,
            @Schema(description = "Plan Id.")
            String planId,
            @Schema(description = "Consumed Amount.")
            String consumedAmount,
            @Schema(description = "Issued At as an ISO 8601 date-time.")
            OffsetDateTime issuedAt,
            @Schema(description = "Expire At as an ISO 8601 date-time.")
            OffsetDateTime expireAt,
            @Schema(description = "Revoked At as an ISO 8601 date-time.")
            OffsetDateTime revokedAt,
            @Schema(description = "Revoked Reason.")
            String revokedReason
    ) {
    }

    public record SyncResult(
            @Schema(description = "Success.")
            boolean success,
            @Schema(description = "Pages.")
            int pages,
            @Schema(description = "Orders Seen.")
            int ordersSeen,
            @Schema(description = "Completed Orders.")
            int completedOrders,
            @Schema(description = "Bindings Updated.")
            int bindingsUpdated,
            @Schema(description = "Message.")
            String message
    ) {
    }
}
