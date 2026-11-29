package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.ghostchu.btn.sparkle.controller.ui.user.dto.UserRelDto;
import com.ghostchu.btn.sparkle.controller.ui.userapp.dto.UserApplicationDto;
import com.ghostchu.btn.sparkle.controller.admin.dto.NavigationModels.PublicNavigationItem;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserSwarmStatistic;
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
            @Schema(description = "How other users may see the account avatar.", allowableValues = {"ORIGINAL", "BLURRED", "HIDDEN"})
            String avatarVisibility,
            @Schema(description = "How other users may see the account nickname.", allowableValues = {"FULL", "BLURRED"})
            String usernameVisibility,
            @Schema(description = "Whether other users may see the account's points.", allowableValues = {"SHOW", "HIDDEN"})
            String pointsVisibility,
            @Schema(description = "Whether other users may see lifetime traffic totals.", allowableValues = {"SHOW", "HIDDEN"})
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
            String nickname,
            String email,
            String avatarUrl,
            OffsetDateTime registerAt,
            OffsetDateTime bannedAt,
            String bannedReason,
            OffsetDateTime unbanAt,
            @Schema(description = "Primary Sparkle role. Use roles for the full role list.")
            String role,
            @Schema(description = "All assigned Sparkle roles, such as user, supporter, moderator or admin.")
            List<String> roles,
            @Schema(description = "Whether the active account currently has administrator access.")
            boolean admin,
            @Schema(description = "Whether the active account has moderator access, including administrators.")
            boolean moderator,
            PrivacySettingsView privacy,
            String nicknameModerationStatus,
            String avatarModerationStatus,
            String nicknameModerationReason,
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
            @Schema(description = "Time of the latest statistics update, or null before the first update.", types = {"string", "null"})
            OffsetDateTime lastUpdateAt,
            @Schema(description = "Configured statistics refresh interval in minutes.")
            int refreshIntervalMinutes,
            @Schema(description = "Length of the aggregation window in days.")
            int windowDays
    ) {
        public static TrafficSummary from(UserSwarmStatistic statistics,
                                          int refreshIntervalMinutes,
                                          int windowDays) {
            if (statistics == null) {
                return empty(refreshIntervalMinutes, windowDays);
            }
            return new TrafficSummary(
                    statistics.getSentTrafficSelfReport(),
                    statistics.getReceivedTrafficSelfReport(),
                    statistics.getSentTrafficOtherAck(),
                    statistics.getReceivedTrafficOtherAck(),
                    statistics.getLastUpdateAt(),
                    refreshIntervalMinutes,
                    windowDays
            );
        }

        public static TrafficSummary empty(int refreshIntervalMinutes, int windowDays) {
            return new TrafficSummary(0, 0, 0, 0, null, refreshIntervalMinutes, windowDays);
        }
    }

    public record SessionResponse(
            @Schema(description = "Whether the request resolved to an existing Sparkle account.")
            boolean authenticated,
            @Schema(description = "Profile of the current account, or null for an anonymous request.")
            UserView user,
            @Schema(description = "Traffic statistics, or null for anonymous requests or when the feature is disabled.")
            TrafficSummary traffic,
            @Schema(description = "Configured navigation visible to the current account. Empty for an anonymous request.")
            List<PublicNavigationItem> navigation
    ) {
        public static SessionResponse anonymous() {
            return new SessionResponse(false, null, null, List.of());
        }
    }

    public record HomeStats(
            Map<String, Long> banHistory,
            Map<String, Long> userApps,
            Map<String, Long> swarmTracker,
            Map<String, Boolean> enabledModules
    ) {
    }

    public record LifetimeTraffic(
            String sentTrafficSelfReport,
            String receivedTrafficSelfReport,
            String sentTrafficOtherAck,
            String receivedTrafficOtherAck,
            OffsetDateTime trackedSince,
            boolean historyPartial,
            OffsetDateTime updatedAt
    ) {
    }

    public record UserProfileResponse(
            UserView user,
            UserRelDto relation,
            String scoreBytesDisplay,
            String scoreBytesRaw,
            LifetimeTraffic lifetimeTraffic
    ) {
    }

    public record PublicUserProfileResponse(
            String id,
            String nickname,
            String avatarUrl,
            PrivacySettingsView privacy,
            String scoreBytesDisplay,
            String scoreBytesRaw,
            boolean anonymous,
            boolean banned,
            boolean self,
            boolean canSendMessage,
            boolean canSendEmail,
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
            boolean sent,
            int remainingToday
    ) {
    }

    public record PrivacyResponse(PrivacySettingsView current) {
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
            long rank,
            Long userId,
            String displayName,
            boolean anonymous,
            String avatarUrl,
            boolean avatarAvailable,
            boolean banned,
            long sentTrafficSelfReport,
            long receivedTrafficSelfReport,
            long sentTrafficOtherAck,
            long receivedTrafficOtherAck
    ) {
    }

    public record RankingResponse(
            RankingEntry self,
            List<RankingEntry> entries
    ) {
    }

    public record PointsRankingEntry(
            long rank,
            Long userId,
            String displayName,
            boolean anonymous,
            String avatarUrl,
            boolean avatarAvailable,
            boolean banned,
            String scoreBytes
    ) {
    }

    public record PointsRankingResponse(
            PointsRankingEntry self,
            List<PointsRankingEntry> entries
    ) {
    }

}
