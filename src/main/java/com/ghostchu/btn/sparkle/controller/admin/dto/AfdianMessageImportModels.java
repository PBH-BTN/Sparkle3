package com.ghostchu.btn.sparkle.controller.admin.dto;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AfdianMessageImportModels {
    private AfdianMessageImportModels() { }

    public record ImportRequest(
            @Schema(description = "Afdian session credential used for this scan, 1 to 512 ASCII letters, digits, underscores or hyphens.", requiredMode = Schema.RequiredMode.REQUIRED)
            String authToken,
            @Schema(description = "Optional PEM key of up to 16384 characters. Sparkle derives the verification keys from this value or uses its configured signing key.")
            String verificationPrivateKey
        ) {
        @Override
        public String toString() { return "ImportRequest[redacted]"; }
    }

    public record ImportStatus(@Schema(description = "State.")
                               String state, @Schema(description = "Dialogs.")
                                             int dialogs, @Schema(description = "Messages.")
                                                          int messages, @Schema(description = "Imported.")
                                                                        int imported,
                               @Schema(description = "Duplicates.")
                               int duplicates, @Schema(description = "Unmatched.")
                                               int unmatched, @Schema(description = "Reconciled.")
                                                              int reconciled, @Schema(description = "Conflicts.")
                                                                              int conflicts) { }

    public record PendingLicense(@Schema(description = "License Id.")
                                 String licenseId, @Schema(description = "External User Id.")
                                                   String externalUserId,
                                 @Schema(description = "Issued At as an ISO 8601 date-time.")
                                 java.time.OffsetDateTime issuedAt) { }

    public record MatchRequest(
            @Schema(description = "UUID of the pending imported license.", requiredMode = Schema.RequiredMode.REQUIRED)
            java.util.UUID licenseId,
            @Schema(description = "Order number of a completed order for the same Afdian account.", requiredMode = Schema.RequiredMode.REQUIRED)
            String orderId
        ) { }
}
