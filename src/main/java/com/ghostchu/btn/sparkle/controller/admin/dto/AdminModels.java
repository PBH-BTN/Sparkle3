package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AdminModels {
    private AdminModels() {
    }

    public record PageResult<T>(
            @Schema(description = "Results on the current page.")
            List<T> records,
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

    public record SystemSample(
            @Schema(description = "Timestamp.")
            long timestamp,
            @Schema(description = "Cpu Usage.")
            double cpuUsage,
            @Schema(description = "Memory Usage.")
            double memoryUsage,
            @Schema(description = "Memory Used.")
            long memoryUsed,
            @Schema(description = "Memory Total.")
            long memoryTotal,
            @Schema(description = "Disk Usage.")
            double diskUsage,
            @Schema(description = "Disk Used.")
            long diskUsed,
            @Schema(description = "Disk Total.")
            long diskTotal
    ) {
    }

    public record JvmInfo(
            @Schema(description = "Available Processors.")
            int availableProcessors,
            @Schema(description = "System Load Average.")
            double systemLoadAverage,
            @Schema(description = "Uptime Millis.")
            long uptimeMillis,
            @Schema(description = "Heap Used.")
            long heapUsed,
            @Schema(description = "Heap Max.")
            long heapMax,
            @Schema(description = "Thread Count.")
            int threadCount,
            @Schema(description = "Java Version.")
            String javaVersion
    ) {
    }

    public record DashboardResponse(
            @Schema(description = "Current.")
            SystemSample current,
            @Schema(description = "History.")
            List<SystemSample> history,
            @Schema(description = "Modules.")
            List<ModuleMetric> modules,
            @Schema(description = "Jvm.")
            JvmInfo jvm,
            @Schema(description = "Generated At as an ISO 8601 date-time.")
            OffsetDateTime generatedAt
    ) {
    }

    public record ModuleMetric(
            @Schema(description = "Key.")
            String key,
            @Schema(description = "Value.")
            long value
    ) {
    }

    public record AdminUserView(
            @Schema(description = "Id.")
            String id,
            @Schema(description = "Email.")
            String email,
            @Schema(description = "The account's display name, subject to applicable visibility rules.")
            String nickname,
            @Schema(description = "The avatar URL, subject to the account's avatar visibility rules.")
            String avatarUrl,
            @Schema(description = "Role.")
            String role,
            @Schema(description = "Roles.")
            List<String> roles,
            @Schema(description = "Avatar Visibility.")
            String avatarVisibility,
            @Schema(description = "Username Visibility.")
            String usernameVisibility,
            @Schema(description = "Points Visibility.")
            String pointsVisibility,
            @Schema(description = "When the Sparkle account was first registered.")
            OffsetDateTime registerAt,
            @Schema(description = "Last Login At as an ISO 8601 date-time.")
            OffsetDateTime lastLoginAt,
            @Schema(description = "When the suspension started. Null when no suspension is reported.")
            OffsetDateTime bannedAt,
            @Schema(description = "Reason for the reported suspension, when available.")
            String bannedReason,
            @Schema(description = "Scheduled end of the suspension, if one has been set.")
            OffsetDateTime unbanAt,
            @Schema(description = "Github Login.")
            String githubLogin,
            @Schema(description = "Score Bytes.")
            String scoreBytes
    ) {
    }

    public record ModerationUserView(
            @Schema(description = "Sparkle account ID as a decimal string.")
            String id,
            @Schema(description = "Public display name when available.")
            String nickname,
            @Schema(description = "Account registration time.")
            OffsetDateTime registerAt,
            @Schema(description = "Start of the current suspension, if suspended.")
            OffsetDateTime bannedAt,
            @Schema(description = "Reason for the current suspension, if available.")
            String bannedReason,
            @Schema(description = "Scheduled end of the current suspension, if set.")
            OffsetDateTime unbanAt
    ) {
    }

    public record AdminApplicationView(
            @Schema(description = "Id.")
            Long id,
            @Schema(description = "The public BTN application identifier used by protocol clients.")
            String appId,
            @Schema(description = "Comment.")
            String comment,
            @Schema(description = "Owner Id.")
            Long ownerId,
            @Schema(description = "Owner Nickname.")
            String ownerNickname,
            @Schema(description = "Owner Email.")
            String ownerEmail,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "Most recent recorded activity, if any.")
            OffsetDateTime lastSeenAt,
            @Schema(description = "When the suspension started. Null when no suspension is reported.")
            OffsetDateTime bannedAt,
            @Schema(description = "Reason for the reported suspension, when available.")
            String bannedReason,
            @Schema(description = "Scheduled end of the suspension, if one has been set.")
            OffsetDateTime unbanAt,
            @Schema(description = "Btn Bypass.")
            Boolean btnBypass,
            @Schema(description = "Installation Id.")
            String installationId,
            @Schema(description = "Last User Agent.")
            String lastUserAgent,
            @Schema(description = "Ban Count.")
            String banCount
    ) {
    }

    public record ApplicationCredentials(
            @Schema(description = "Application.")
            AdminApplicationView application,
            @Schema(description = "The public BTN application identifier used by protocol clients.")
            String appId,
            @Schema(description = "App Secret.")
            String appSecret
    ) {
    }

    public record RuleSummary(
            @Schema(description = "Type.")
            String type,
            @Schema(description = "Count.")
            long count
    ) {
    }

    public record RuntimeConfigView(
            @Schema(description = "Lowest supported BTN protocol version, at least 1.")
            int protocolMinVersion,
            @Schema(description = "Highest supported BTN protocol version, at least protocolMinVersion and at most 10000.")
            int protocolMaxVersion,
            @Schema(description = "Query Ip Pow Captcha.")
            boolean queryIpPowCaptcha,
            @Schema(description = "Client Discovery Enabled.")
            boolean clientDiscoveryEnabled,
            @Schema(description = "Swarm Statistics Enabled.")
            boolean swarmStatisticsEnabled,
            @Schema(description = "Minutes between swarm statistics refreshes, from 1 to 10080.")
            int swarmStatisticsRefreshMinutes,
            @Schema(description = "Swarm statistics aggregation window, from 1 to 90 days.")
            int swarmStatisticsWindowDays,
            @Schema(description = "Homepage Network Traffic Enabled.")
            Boolean homepageNetworkTrafficEnabled,
            @Schema(description = "Homepage Network Traffic Staff Only.")
            Boolean homepageNetworkTrafficStaffOnly,
            @Schema(description = "Homepage Total Loss Staff Only.")
            Boolean homepageTotalLossStaffOnly,
            @Schema(description = "Homepage Reported Staff Only.")
            Boolean homepageReportedStaffOnly,
            @Schema(description = "Homepage Confirmed Staff Only.")
            Boolean homepageConfirmedStaffOnly,
            @Schema(description = "Homepage Activity Staff Only.")
            Boolean homepageActivityStaffOnly,
            @Schema(description = "Homepage Average Loss Staff Only.")
            Boolean homepageAverageLossStaffOnly,
            @Schema(description = "Non-blank email subject template containing {{title}}, up to 255 characters.")
            String userContactEmailSubjectTemplate,
            @Schema(description = "Non-blank email body template containing {{content}}, up to 20000 characters.")
            String userContactEmailBodyTemplate
    ) {
    }

    public record UserContactEmailAuditView(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Sender Id.")
            String senderId,
            @Schema(description = "Sender Nickname.")
            String senderNickname,
            @Schema(description = "Sender Email.")
            String senderEmail,
            @Schema(description = "Recipient Id.")
            String recipientId,
            @Schema(description = "Recipient Nickname.")
            String recipientNickname,
            @Schema(description = "Recipient Email.")
            String recipientEmail,
            @Schema(description = "Subject.")
            String subject,
            @Schema(description = "Sender Ip.")
            String senderIp,
            @Schema(description = "Sender User Agent.")
            String senderUserAgent,
            @Schema(description = "Sent At as an ISO 8601 date-time.")
            OffsetDateTime sentAt
    ) {
    }
}
