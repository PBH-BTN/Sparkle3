package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class MemberPlatformAdminModels {
    private MemberPlatformAdminModels() {
    }

    public record TransactionView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Provider.")
            String provider,
            @Schema(description = "Transaction Id.")
            String transactionId,
            @Schema(description = "External User Id.")
            String externalUserId,
            @Schema(description = "External User Name.")
            String externalUserName,
            @Schema(description = "Type.")
            String type,
            @Schema(description = "Sku.")
            String sku,
            @Schema(description = "Product Name.")
            String productName,
            @Schema(description = "Amount.")
            BigDecimal amount,
            @Schema(description = "Currency.")
            String currency,
            @Schema(description = "Amount Cny.")
            BigDecimal amountCny,
            @Schema(description = "Amount Base.")
            BigDecimal amountBase,
            @Schema(description = "Base Currency.")
            String baseCurrency,
            @Schema(description = "Status.")
            String status,
            @Schema(description = "Occurred At as an ISO 8601 date-time.")
            OffsetDateTime occurredAt,
            @Schema(description = "Remote Present.")
            boolean remotePresent,
            @Schema(description = "License Consumed.")
            boolean licenseConsumed,
            @Schema(description = "First Seen At as an ISO 8601 date-time.")
            OffsetDateTime firstSeenAt,
            @Schema(description = "Last Reconciled At as an ISO 8601 date-time.")
            OffsetDateTime lastReconciledAt,
            @Schema(description = "Last Changed At as an ISO 8601 date-time.")
            OffsetDateTime lastChangedAt
    ) {
    }

    public record TransactionPage(
            @Schema(description = "Items.")
            List<TransactionView> items,
            @Schema(description = "Total.")
            long total,
            @Schema(description = "Page.")
            long page,
            @Schema(description = "Size.")
            long size
    ) {
    }

    public record SyncRunView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Provider.")
            String provider,
            @Schema(description = "Status.")
            String status,
            @Schema(description = "Started At as an ISO 8601 date-time.")
            OffsetDateTime startedAt,
            @Schema(description = "Completed At as an ISO 8601 date-time.")
            OffsetDateTime completedAt,
            @Schema(description = "Pages Fetched.")
            int pagesFetched,
            @Schema(description = "Records Seen.")
            int recordsSeen,
            @Schema(description = "Inserted Count.")
            int insertedCount,
            @Schema(description = "Updated Count.")
            int updatedCount,
            @Schema(description = "Unchanged Count.")
            int unchangedCount,
            @Schema(description = "Missing Count.")
            int missingCount,
            @Schema(description = "Error Message.")
            String errorMessage
    ) {
    }

    public record AuditEventView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Sync Run Id.")
            long syncRunId,
            @Schema(description = "Provider.")
            String provider,
            @Schema(description = "Transaction Id.")
            String transactionId,
            @Schema(description = "Event Type.")
            String eventType,
            @Schema(description = "Changed Fields.")
            List<String> changedFields,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt
    ) {
    }

    public record ReconciliationView(
            @Schema(description = "Runs.")
            List<SyncRunView> runs,
            @Schema(description = "Events.")
            List<AuditEventView> events
    ) {
    }

    public record LicenseAdminView(
            @Schema(description = "License Id.")
            String licenseId,
            @Schema(description = "Btn User Id.")
            String btnUserId,
            @Schema(description = "Btn Nickname.")
            String btnNickname,
            @Schema(description = "Provider.")
            String provider,
            @Schema(description = "Source Type.")
            String sourceType,
            @Schema(description = "Source Order No.")
            String sourceOrderNo,
            @Schema(description = "Plan Id.")
            String planId,
            @Schema(description = "Consumed Amount.")
            String consumedAmount,
            @Schema(description = "Currency of the consumed amount, or null when the historical currency is unknown.")
            String consumedCurrency,
            @Schema(description = "Status.")
            String status,
            @Schema(description = "Issued At as an ISO 8601 date-time.")
            OffsetDateTime issuedAt,
            @Schema(description = "Start At as an ISO 8601 date-time.")
            OffsetDateTime startAt,
            @Schema(description = "Expire At as an ISO 8601 date-time.")
            OffsetDateTime expireAt,
            @Schema(description = "Revoked At as an ISO 8601 date-time.")
            OffsetDateTime revokedAt,
            @Schema(description = "Revoked Reason.")
            String revokedReason,
            @Schema(description = "Slot Returned.")
            boolean slotReturned
    ) {
    }

    public record LicensePage(
            @Schema(description = "Items.")
            List<LicenseAdminView> items,
            @Schema(description = "Total.")
            long total,
            @Schema(description = "Page.")
            long page,
            @Schema(description = "Size.")
            long size,
            @Schema(description = "Base Currency.")
            String baseCurrency
    ) {
    }
}
