package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class MessageModels {
    private MessageModels() {
    }

    public record NotificationPreferenceView(
            @Schema(description = "Stable notification category key.")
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
            String senderKind,
            String category,
            String subject,
            String content,
            OffsetDateTime createdAt,
            @Schema(description = "Time the recipient marked the inbox entry read, or null when unread.", nullable = true)
            OffsetDateTime readAt,
            boolean read,
            boolean broadcast,
            boolean emailRequested,
            boolean emailForced,
            String emailStatus,
            @Schema(description = "True for a direct conversation entry sent by the current caller.")
            boolean outgoing,
            @Schema(description = "Other participant's account identifier, as a decimal string. Null for messages without a conversation peer.", nullable = true)
            String peerUserId,
            String peerDisplayName
    ) {
    }

    public record InboxPage(
            List<InboxMessageView> records,
            long current,
            long size,
            long total,
            long pages
    ) {
    }

    public record UnreadMessageCount(int count) {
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
            boolean sent,
            int remainingToday
    ) {
    }

    public record StaffMessageRequest(
            String subject,
            String content,
            String category,
            Long recipientId,
            boolean systemIdentity,
            boolean forceEmail
    ) {
    }

    public record StaffMessageResult(
            int recipients,
            UUID dispatchId,
            int remainingToday
    ) {
    }
}
