package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.constants.AvatarVisibility;
import com.ghostchu.btn.sparkle.constants.LifetimeTrafficVisibility;
import com.ghostchu.btn.sparkle.constants.PointsVisibility;
import com.ghostchu.btn.sparkle.constants.UsernameVisibility;
import com.ghostchu.btn.sparkle.controller.ui.user.dto.UserRelDto;
import com.ghostchu.btn.sparkle.controller.ui.userapp.dto.UserApplicationDto;
import com.ghostchu.btn.sparkle.controller.admin.dto.NavigationModels.PublicNavigationItem;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.service.dto.UserSwarmStatisticTrackRankingDto;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class UiModels {
    private UiModels() {
    }

    public record PrivacySettingsView(
            @Schema(description = "How other users may see the account avatar.", implementation = AvatarVisibility.class)
            String avatarVisibility,
            @Schema(description = "How other users may see the account nickname.", implementation = UsernameVisibility.class)
            String usernameVisibility,
            @Schema(description = "Whether other users may see the account's points.", implementation = PointsVisibility.class)
            String pointsVisibility,
            @Schema(description = "Whether other users may see lifetime traffic totals.", implementation = LifetimeTrafficVisibility.class)
            String lifetimeTrafficVisibility
    ) {
        public static PrivacySettingsView from(UserPrivacySettings settings) {
            return new PrivacySettingsView(
                    settings.avatarVisibility().name(),
                    settings.usernameVisibility().name(),
                    settings.pointsVisibility().name(),
                    settings.lifetimeTrafficVisibility().name()
            );
        }
    }

    public record UserView(
            @Schema(description = "Sparkle account ID as a decimal string.", example = "12345")
            String id,
            @Schema(description = "Account display name.")
            String nickname,
            @Schema(description = "Email address associated with the signed-in account.")
            String email,
            @Schema(description = "Avatar URL for the signed-in account.", nullable = true)
            String avatarUrl,
            @Schema(description = "When this account was first registered.")
            OffsetDateTime registerAt,
            @Schema(description = "When the active suspension began. Null if the account is not suspended.", nullable = true)
            OffsetDateTime bannedAt,
            @Schema(description = "Reason for the active suspension. Null when unavailable.", nullable = true)
            String bannedReason,
            @Schema(description = "Scheduled end of the active suspension. Null when unset.", nullable = true)
            OffsetDateTime unbanAt,
            @Schema(description = "Primary Sparkle role. Use roles for the full role list.")
            String role,
            @Schema(description = "All assigned Sparkle roles, such as user, supporter, moderator or admin.")
            List<String> roles,
            @Schema(description = "Whether the active account currently has administrator access.")
            boolean admin,
            @Schema(description = "Whether the active account has moderator access, including administrators.")
            boolean moderator,
            @Schema(description = "Current visibility preferences for this account.")
            PrivacySettingsView privacy,
            @Schema(description = "Moderation state of the current display name.", nullable = true)
            String nicknameModerationStatus,
            @Schema(description = "Moderation state of the current avatar.", nullable = true)
            String avatarModerationStatus,
            @Schema(description = "Reason for the current display-name moderation decision.", nullable = true)
            String nicknameModerationReason,
            @Schema(description = "Reason for the current avatar moderation decision.", nullable = true)
            String avatarModerationReason
    ) {
        public static UserView from(User user, UserPrivacySettings privacy) {
            boolean suspended = user.isSuspended();
            return new UserView(
                    String.valueOf(user.getId()),
                    user.getNickname(),
                    user.getEmail(),
                    user.getAvatarUrl(),
                    user.getRegisterAt(),
                    suspended ? user.getBannedAt() : null,
                    suspended ? user.getBannedReason() : null,
                    suspended ? user.getUnbanAt() : null,
                    user.getRole(),
                    user.roleNames(),
                    AdminPolicy.isAdmin(user),
                    AdminPolicy.hasModeratorAccess(user),
                    PrivacySettingsView.from(privacy),
                    user.getNicknameModerationStatus(),
                    user.getAvatarModerationStatus(),
                    user.getNicknameModerationReason(),
                    user.getAvatarModerationReason()
            );
        }
    }

    public record TrafficSummary(
            @Schema(description = "Uploaded bytes reported by this account's BTN applications.")
            long sentTrafficSelfReport,
            @Schema(description = "Downloaded bytes reported by this account's BTN applications.")
            long receivedTrafficSelfReport,
            @Schema(description = "Uploaded bytes observed and acknowledged by other BTN clients.")
            long sentTrafficOtherAck,
            @Schema(description = "Downloaded bytes observed and acknowledged by other BTN clients.")
            long receivedTrafficOtherAck,
            @Schema(description = "Time of the statistics reading, or null when no daily traffic is recorded in the window.", types = {"string", "null"})
            OffsetDateTime lastUpdateAt,
            @Schema(description = "Length of the aggregation window in UTC calendar days.")
            int windowDays
    ) {
        public static TrafficSummary from(UserSwarmStatisticTrackRankingDto statistics,
                                          int windowDays) {
            if (statistics == null) {
                return empty(windowDays);
            }
            return new TrafficSummary(
                    statistics.getSentTrafficSelfReport() == null ? 0L : statistics.getSentTrafficSelfReport(),
                    statistics.getReceivedTrafficSelfReport() == null ? 0L : statistics.getReceivedTrafficSelfReport(),
                    statistics.getSentTrafficOtherAck() == null ? 0L : statistics.getSentTrafficOtherAck(),
                    statistics.getReceivedTrafficOtherAck() == null ? 0L : statistics.getReceivedTrafficOtherAck(),
                    OffsetDateTime.now(),
                    windowDays
            );
        }

        public static TrafficSummary empty(int windowDays) {
            return new TrafficSummary(0, 0, 0, 0, null, windowDays);
        }
    }

    public record ImpersonationView(
            @Schema(description = "Whether the current browser session is switched to another account.")
            boolean active,
            @Schema(description = "Sparkle account ID of the original administrator.")
            String originalUserId,
            @Schema(description = "Display name of the original administrator.", nullable = true)
            String originalNickname
    ) {
    }

    public record ImpersonationActionResponse(
            @Schema(description = "Whether the session is now switched to another account.")
            boolean active,
            @Schema(description = "Active target user ID when switched, or null when restored.", nullable = true)
            String targetUserId
    ) {
    }

    public record SessionResponse(
            @Schema(description = "Whether the request resolved to an existing Sparkle account.")
            boolean authenticated,
            @Schema(description = "Profile of the current account, or null for an anonymous request.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            UserView user,
            @Schema(description = "Traffic statistics, or null for anonymous requests or when the feature is disabled.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            TrafficSummary traffic,
            @Schema(description = "Configured navigation visible to the current account. Empty for an anonymous request.")
            List<PublicNavigationItem> navigation,
            @Schema(description = "Original administrator session details when impersonating another account, or null otherwise.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            ImpersonationView impersonation
    ) {
        public SessionResponse(
                boolean authenticated,
                UserView user,
                TrafficSummary traffic,
                List<PublicNavigationItem> navigation
        ) {
            this(authenticated, user, traffic, navigation, null);
        }

        public static SessionResponse anonymous() {
            return new SessionResponse(false, null, null, List.of(), null);
        }
    }

    public record HomeStats(
            @Schema(description = "Cached ban record counts by time window.", implementation = HomeStatisticWindows.class)
            Map<String, Long> banHistory,
            @Schema(description = "Cached active BTN application counts by time window.", implementation = HomeStatisticWindows.class)
            Map<String, Long> userApps,
            @Schema(description = "Cached swarm observation counts by time window.", implementation = HomeStatisticWindows.class)
            Map<String, Long> swarmTracker,
            @Schema(description = "Homepage visibility or availability by module ID.", implementation = HomeModuleAvailability.class)
            Map<String, Boolean> enabledModules
    ) {
    }

    @Schema(requiredProperties = {"allTime", "last30Days", "last14Days", "last7Days", "last24Hours"})
    private record HomeStatisticWindows(
            @Schema(description = "Count across all retained observations. Defaults to zero when unavailable.", minimum = "0") long allTime,
            @Schema(description = "Count in the preceding 30 days.", minimum = "0") long last30Days,
            @Schema(description = "Count in the preceding 14 days.", minimum = "0") long last14Days,
            @Schema(description = "Count in the preceding 7 days.", minimum = "0") long last7Days,
            @Schema(description = "Count in the preceding 24 hours.", minimum = "0") long last24Hours
    ) {
    }

    @Schema(additionalPropertiesSchema = Boolean.class)
    private record HomeModuleAvailability(
            @JsonProperty("ban-history") @Schema(description = "Ban-history counts are displayed.") boolean banHistory,
            @JsonProperty("active-apps") @Schema(description = "Active application counts are displayed.") boolean activeApps,
            @JsonProperty("swarm-tracker") @Schema(description = "Swarm observation counts are displayed.") boolean swarmTracker,
            @Schema(description = "Torrent counts are displayed.") boolean torrents,
            @JsonProperty("network-charts") @Schema(description = "Network statistics charts are available.") boolean networkCharts,
            @JsonProperty("companion-charts") @Schema(description = "Companion client statistics charts are available.") boolean companionCharts,
            @JsonProperty("ip-flags") @Schema(description = "IP observation flag statistics are available.") boolean ipFlags,
            @JsonProperty("network-traffic") @Schema(description = "At least one traffic metric group is visible.") boolean networkTraffic,
            @JsonProperty("network-reported") @Schema(description = "Reported upload and download metrics are visible.") boolean networkReported,
            @JsonProperty("network-confirmed") @Schema(description = "Confirmed upload and download metrics are visible.") boolean networkConfirmed,
            @JsonProperty("network-activity") @Schema(description = "Network activity duration is visible.") boolean networkActivity,
            @JsonProperty("network-average-loss") @Schema(description = "Average traffic loss is visible.") boolean networkAverageLoss,
            @JsonProperty("network-total-loss") @Schema(description = "Total traffic loss is visible.") boolean networkTotalLoss
    ) {
    }

    public record LifetimeTraffic(
            @Schema(description = "Lifetime upload bytes reported by this account as a decimal string.")
            String sentTrafficSelfReport,
            @Schema(description = "Lifetime download bytes reported by this account as a decimal string.")
            String receivedTrafficSelfReport,
            @Schema(description = "Lifetime upload bytes confirmed by other BTN participants as a decimal string.")
            String sentTrafficOtherAck,
            @Schema(description = "Lifetime download bytes confirmed by other BTN participants as a decimal string.")
            String receivedTrafficOtherAck,
            @Schema(description = "Timestamp from which the available lifetime traffic history is tracked.")
            OffsetDateTime trackedSince,
            @Schema(description = "Whether the available history covers only part of the account lifetime.")
            boolean historyPartial,
            @Schema(description = "Time of the most recent lifetime traffic update.")
            OffsetDateTime updatedAt
    ) {
    }

    public record UserProfileResponse(
            @Schema(description = "Signed-in account profile.")
            UserView user,
            @Schema(description = "Linked account information when available.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            UserRelDto relation,
            @Schema(description = "Formatted point balance.")
            String scoreBytesDisplay,
            @Schema(description = "Point balance as a decimal string.")
            String scoreBytesRaw,
            @Schema(description = "Lifetime traffic totals when history is available.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            LifetimeTraffic lifetimeTraffic
    ) {
    }

    public record PublicUserProfileResponse(
            @Schema(description = "Target Sparkle account ID as a decimal string.")
            String id,
            @Schema(description = "Visible display name under the target account privacy and moderation settings.", nullable = true)
            String nickname,
            @Schema(description = "Visible avatar URL under the target account privacy and moderation settings.", nullable = true)
            String avatarUrl,
            @Schema(description = "Target account visibility choices.")
            PrivacySettingsView privacy,
            @Schema(description = "Formatted point balance where visible.", nullable = true)
            String scoreBytesDisplay,
            @Schema(description = "Point balance as a decimal string where visible.", nullable = true)
            String scoreBytesRaw,
            @Schema(description = "Whether the display name is hidden from the caller.")
            boolean anonymous,
            @Schema(description = "Whether the target account is currently suspended.")
            boolean banned,
            @Schema(description = "Whether the target is the current account.")
            boolean self,
            @Schema(description = "Whether the caller can send an inbox message to the target.")
            boolean canSendMessage,
            @Schema(description = "Whether the caller can send a contact email to the target.")
            boolean canSendEmail,
            @Schema(description = "Lifetime traffic totals when visible and available.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            LifetimeTraffic lifetimeTraffic
    ) {
    }

    public record ContactEmailRequest(
            @Schema(description = "Plain-text email subject. The sanitized subject must be nonempty.", minLength = 1,
                    maxLength = 80, requiredMode = Schema.RequiredMode.REQUIRED)
            String subject,
            @Schema(description = "Plain-text email content. The sanitized content must be nonempty.", minLength = 1,
                    maxLength = 2000, requiredMode = Schema.RequiredMode.REQUIRED)
            String content
    ) {
    }

    public record ContactEmailResult(
            @Schema(description = "Whether the email was sent.")
            boolean sent,
            @Schema(description = "How many contact emails remain before the daily limit.")
            int remainingToday
    ) {
    }

    public record PrivacyResponse(
            @Schema(description = "Effective profile visibility preferences.") PrivacySettingsView current
    ) {
    }

    public record ApplicationCredentials(
            @Schema(description = "Metadata for the BTN application receiving the credential.")
            UserApplicationDto application,
            @Schema(description = "Public BTN application identifier used in BTN protocol requests.")
            String appId,
            @Schema(description = "Secret for the BTN application. This response is returned by application creation and secret reset.")
            String appSecret
    ) {
    }

    public record RankingEntry(
            @Schema(description = "One-based place on the traffic leaderboard.")
            long rank,
            @Schema(description = "Sparkle account ID for this entry.")
            Long userId,
            @Schema(description = "Visible display name for the entry. Null when hidden or omitted.", nullable = true)
            String displayName,
            @Schema(description = "Whether the account name is hidden from the viewer.")
            boolean anonymous,
            @Schema(description = "Avatar URL when available and visible.", nullable = true)
            String avatarUrl,
            @Schema(description = "Whether the viewer can load this account avatar.")
            boolean avatarAvailable,
            @Schema(description = "Whether the leaderboard account is suspended.")
            boolean banned,
            @Schema(description = "Upload bytes reported in the ranking window.")
            long sentTrafficSelfReport,
            @Schema(description = "Download bytes reported in the ranking window.")
            long receivedTrafficSelfReport,
            @Schema(description = "Upload bytes confirmed by other BTN participants in the ranking window.")
            long sentTrafficOtherAck,
            @Schema(description = "Download bytes confirmed by other BTN participants in the ranking window.")
            long receivedTrafficOtherAck
    ) {
    }

    public record TrafficRank(
            @Schema(description = "The caller's one-based traffic rank, or null when unranked.", types = {"integer", "null"})
            Long rank
    ) {
    }

    public record RankingResponse(
            @Schema(description = "The caller’s traffic leaderboard entry when present.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            RankingEntry self,
            @Schema(description = "Published traffic leaderboard entries.")
            List<RankingEntry> entries
    ) {
    }

    public record PointsRankingEntry(
            @Schema(description = "One-based place on the points leaderboard.")
            long rank,
            @Schema(description = "Sparkle account ID for this entry.")
            Long userId,
            @Schema(description = "Visible display name for the entry. Null when hidden or omitted.", nullable = true)
            String displayName,
            @Schema(description = "Whether the account name is hidden from the viewer.")
            boolean anonymous,
            @Schema(description = "Avatar URL when available and visible.", nullable = true)
            String avatarUrl,
            @Schema(description = "Whether the viewer can load this account avatar.")
            boolean avatarAvailable,
            @Schema(description = "Whether the leaderboard account is suspended.")
            boolean banned,
            @Schema(description = "Point balance as a decimal string.")
            String scoreBytes
    ) {
    }

    public record PointsRankingResponse(
            @Schema(description = "The caller’s points leaderboard entry when present.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            PointsRankingEntry self,
            @Schema(description = "Published points leaderboard entries.")
            List<PointsRankingEntry> entries
    ) {
    }

}
