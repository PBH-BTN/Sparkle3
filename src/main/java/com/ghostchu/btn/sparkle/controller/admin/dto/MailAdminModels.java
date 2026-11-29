package com.ghostchu.btn.sparkle.controller.admin.dto;

import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings.MailSecurity;

import java.time.OffsetDateTime;
import io.swagger.v3.oas.annotations.media.Schema;

public final class MailAdminModels {
    private MailAdminModels() {
    }

    public record AuditSettings(
            @Schema(description = "Whether to save a record when the SMTP server accepts an outgoing email.", requiredMode = Schema.RequiredMode.REQUIRED)
            Boolean enabled,
            @Schema(description = "Independent SMTP blind-copy mailbox. An empty string disables copying.", requiredMode = Schema.RequiredMode.REQUIRED)
            String bccAddress
    ) {
    }

    public record AuditEntry(
            @Schema(description = "Audit record identifier represented as a decimal string.")
            String id,
            @Schema(description = "Time the SMTP server accepted the message.")
            OffsetDateTime sentAt,
            @Schema(description = "SMTP sender address.")
            String fromAddress,
            @Schema(description = "Primary recipient address.")
            String recipientAddress,
            @Schema(description = "Email subject.")
            String subject,
            @Schema(description = "Whether the configured blind-copy recipient was added to the delivery.")
            boolean blindCopied
    ) {
    }

    public record MailSettingsView(
            @Schema(description = "Smtp.")
            SmtpView smtp,
            @Schema(description = "Pop3.")
            Pop3View pop3,
            @Schema(description = "System Sender.")
            SenderView systemSender,
            @Schema(description = "User Sender.")
            SenderView userSender,
            @Schema(description = "Smtp Password Configured.")
            boolean smtpPasswordConfigured,
            @Schema(description = "Pop3 Password Configured.")
            boolean pop3PasswordConfigured,
            @Schema(description = "Ingestion.")
            IngestionStatusView ingestion
    ) {
    }

    public record SmtpView(
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Host.")
            String host,
            @Schema(description = "Port.")
            int port,
            @Schema(description = "Username.")
            String username,
            @Schema(description = "Security.")
            MailSecurity security,
            @Schema(description = "Auth.")
            boolean auth,
            @Schema(description = "Connection Timeout Seconds.")
            int connectionTimeoutSeconds,
            @Schema(description = "Read Timeout Seconds.")
            int readTimeoutSeconds,
            @Schema(description = "Write Timeout Seconds.")
            int writeTimeoutSeconds,
            @Schema(description = "From Address.")
            String fromAddress,
            @Schema(description = "From Name.")
            String fromName
    ) {
    }

    public record Pop3View(
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Host.")
            String host,
            @Schema(description = "Port.")
            int port,
            @Schema(description = "Username.")
            String username,
            @Schema(description = "Security.")
            MailSecurity security,
            @Schema(description = "Reply Address.")
            String replyAddress,
            @Schema(description = "Poll Interval Seconds.")
            int pollIntervalSeconds,
            @Schema(description = "Connection Timeout Seconds.")
            int connectionTimeoutSeconds,
            @Schema(description = "Max Messages Per Poll.")
            int maxMessagesPerPoll
    ) {
    }

    public record SenderView(
            @Schema(description = "Address.")
            String address,
            @Schema(description = "Name.")
            String name
        ) {
    }

    public record IngestionStatusView(
            @Schema(description = "Running.")
            boolean running,
            @Schema(description = "Last Scan At as an ISO 8601 date-time.")
            OffsetDateTime lastScanAt,
            @Schema(description = "Last Success At as an ISO 8601 date-time.")
            OffsetDateTime lastSuccessAt,
            @Schema(description = "Next Scan At as an ISO 8601 date-time.")
            OffsetDateTime nextScanAt,
            @Schema(description = "Last Imported.")
            int lastImported,
            @Schema(description = "Last Skipped.")
            int lastSkipped,
            @Schema(description = "Last Failed.")
            int lastFailed,
            @Schema(description = "Total Imported.")
            long totalImported,
            @Schema(description = "Last Error.")
            String lastError
    ) {
    }

    public record MailSettingsUpdate(
            @Schema(description = "Smtp Enabled.")
            boolean smtpEnabled,
            @Schema(description = "Smtp Host.")
            String smtpHost,
            @Schema(description = "Smtp Port.")
            int smtpPort,
            @Schema(description = "Smtp Username.")
            String smtpUsername,
            @Schema(description = "Smtp Password.")
            String smtpPassword,
            @Schema(description = "Clear Smtp Password.")
            boolean clearSmtpPassword,
            @Schema(description = "Smtp Security.")
            MailSecurity smtpSecurity,
            @Schema(description = "Smtp Auth.")
            boolean smtpAuth,
            @Schema(description = "Smtp Connection Timeout Seconds.")
            int smtpConnectionTimeoutSeconds,
            @Schema(description = "Smtp Read Timeout Seconds.")
            int smtpReadTimeoutSeconds,
            @Schema(description = "Smtp Write Timeout Seconds.")
            int smtpWriteTimeoutSeconds,
            @Schema(description = "Smtp From Address.")
            String smtpFromAddress,
            @Schema(description = "Smtp From Name.")
            String smtpFromName,
            @Schema(description = "Pop3 Enabled.")
            boolean pop3Enabled,
            @Schema(description = "Pop3 Host.")
            String pop3Host,
            @Schema(description = "Pop3 Port.")
            int pop3Port,
            @Schema(description = "Pop3 Username.")
            String pop3Username,
            @Schema(description = "Pop3 Password.")
            String pop3Password,
            @Schema(description = "Clear Pop3 Password.")
            boolean clearPop3Password,
            @Schema(description = "Pop3 Security.")
            MailSecurity pop3Security,
            @Schema(description = "Pop3 Reply Address.")
            String pop3ReplyAddress,
            @Schema(description = "Pop3 Poll Interval Seconds.")
            int pop3PollIntervalSeconds,
            @Schema(description = "Pop3 Connection Timeout Seconds.")
            int pop3ConnectionTimeoutSeconds,
            @Schema(description = "Pop3 Max Messages Per Poll.")
            int pop3MaxMessagesPerPoll,
            @Schema(description = "System Sender.")
            SenderView systemSender,
            @Schema(description = "User Sender.")
            SenderView userSender
    ) {
    }

    public record TestSmtpRequest(
            @Schema(description = "Recipient.")
            String recipient
        ) {
    }

    public record TestResult(
            @Schema(description = "Success.")
            boolean success,
            @Schema(description = "Message.")
            String message
        ) {
    }
}
