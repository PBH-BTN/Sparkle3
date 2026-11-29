package com.ghostchu.btn.sparkle.constants;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Arrays;
import java.util.Optional;

@Schema(description = "Notification type and default delivery rules.", enumAsRef = true)
public enum NotificationCategory {
    @Schema(description = "Mandatory notices related to legal or compliance obligations.")
    LEGAL_COMPLIANCE(true),
    @Schema(description = "Mandatory notifications about account security.")
    ACCOUNT_SECURITY(true),
    @Schema(description = "Data export updates. Inbox delivery is required and email is optional.")
    DATA_EXPORT(false),
    @Schema(description = "Security notifications for connected clients and their applications.")
    CLIENT_SECURITY(false),
    @Schema(description = "Significant service and community announcements.")
    MAJOR_ANNOUNCEMENT(false),
    @Schema(description = "Routine service and community announcements.")
    DAILY_ANNOUNCEMENT(false),
    @Schema(description = "Release changes and update notes.")
    CHANGELOG(false),
    @Schema(description = "Private messages from another user.")
    DIRECT_MESSAGE(false),
    @Schema(description = "Notifications about community interactions.")
    SOCIAL_ALERT(false),
    @Schema(description = "General service notifications.")
    GENERAL_NOTICE(false);

    private final boolean mandatory;

    NotificationCategory(boolean mandatory) {
        this.mandatory = mandatory;
    }

    public boolean isInboxRequired() {
        return mandatory || this == DATA_EXPORT;
    }

    public boolean isMandatory() {
        return mandatory;
    }

    public static Optional<NotificationCategory> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Arrays.stream(values())
                .filter(category -> category.name().equalsIgnoreCase(value.trim()))
                .findFirst();
    }
}
