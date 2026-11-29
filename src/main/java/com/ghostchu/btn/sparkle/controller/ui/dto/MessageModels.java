package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.ghostchu.btn.sparkle.constants.NotificationCategory;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class MessageModels {
    private MessageModels() {
    }

    public record NotificationPreferenceView(
            @Schema(description = "Stable notification category key.", implementation = NotificationCategory.class)
            String category,
            @Schema(description = "Whether future notifications in the category appear in the inbox.")
            boolean inboxEnabled,
            @Schema(description = "Whether future notifications in the category are delivered by email.")
            boolean emailEnabled,
            @Schema(description = "Whether the entire category preference is mandatory.")
            boolean locked
    ) {
    }

    public record NotificationPreferencesResponse(
            @Schema(description = "Preferences.")
            List<NotificationPreferenceView> preferences
    ) {
    }

    public record NotificationPreferenceUpdate(
            @Schema(description = "Case-insensitive key from the effective notification preferences.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String category,
            @Schema(description = "New inbox preference. Omit or send null to keep the current value. Mandatory inbox delivery is preserved.", nullable = true)
            Boolean inboxEnabled,
            @Schema(description = "New email preference. Omit or send null to keep the current value. Mandatory email delivery is preserved.", nullable = true)
            Boolean emailEnabled
    ) {
    }

    public record NotificationPreferencesUpdate(
            @Schema(description = "Category updates to apply. Preferences omitted from this list are unchanged.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            List<NotificationPreferenceUpdate> preferences
    ) {
    }

    public record InboxMessageView(
            @Schema(description = "Inbox entry identifier used to read, delete or view the conversation.")
            long id,
            @Schema(description = "Sender name visible to the caller, subject to account privacy and moderation.")
            String senderDisplayName,
            @Schema(description = "Sender Kind.")
            String senderKind,
            @Schema(description = "Category.")
            String category,
            @Schema(description = "Subject.")
            String subject,
            @Schema(description = "Content.")
            String content,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "Time the recipient marked the inbox entry read, or null when unread.", nullable = true)
            OffsetDateTime readAt,
            @Schema(description = "Read.")
            boolean read,
            @Schema(description = "Broadcast.")
            boolean broadcast,
            @Schema(description = "Email Requested.")
            boolean emailRequested,
            @Schema(description = "Email Forced.")
            boolean emailForced,
            @Schema(description = "Email Status.")
            String emailStatus,
            @Schema(description = "True for a direct conversation entry sent by the current caller.")
            boolean outgoing,
            @Schema(description = "Other participant's account identifier, as a decimal string. Null for messages without a conversation peer.", nullable = true)
            String peerUserId,
            @Schema(description = "Peer Display Name.")
            String peerDisplayName
    ) {
    }

    public record InboxPage(
            @Schema(description = "Results on the current page.")
            List<InboxMessageView> records,
            @Schema(description = "One-based page number returned by the server.")
            long current,
            @Schema(description = "Maximum number of records on one page.")
            long size,
            @Schema(description = "Total matching records across all pages.")
            long total,
            @Schema(description = "Total number of available pages.")
            long pages
    ) {
    }

    public record UnreadMessageCount(
            @Schema(description = "Count.")
            int count
        ) {
    }

    public record SendMessageRequest(
            @Schema(description = "Plain-text subject after normalization.", minLength = 1, maxLength = 500,
                    requiredMode = Schema.RequiredMode.REQUIRED)
            String subject,
            @Schema(description = "Plain-text direct message. Surrounding whitespace is removed.", minLength = 1,
                    maxLength = 20000, requiredMode = Schema.RequiredMode.REQUIRED)
            String content
    ) {
    }

    public record SendMessageResult(
            @Schema(description = "Sent.")
            boolean sent,
            @Schema(description = "Remaining Today.")
            int remainingToday
    ) {
    }

    public record StaffMessageRequest(
            @Schema(description = "Non-blank subject, up to 500 characters after normalization.")
            String subject,
            @Schema(description = "Non-blank message body, up to 20000 characters after trimming.")
            String content,
            @Schema(description = "Notification category used to apply recipient preferences.")
            String category,
            @Schema(description = "Optional Sparkle recipient ID. Omit to broadcast to active accounts.")
            Long recipientId,
            @Schema(description = "True uses the Sparkle BTN sender identity.")
            boolean systemIdentity,
            @Schema(description = "True requests email delivery regardless of the recipient's email preference.")
            boolean forceEmail
    ) {
    }

    public record StaffMessageResult(
            @Schema(description = "Recipients.")
            int recipients,
            @Schema(description = "Dispatch Id as a UUID.")
            UUID dispatchId,
            @Schema(description = "Remaining Today.")
            int remainingToday
    ) {
    }
}
