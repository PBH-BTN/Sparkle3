package com.ghostchu.btn.sparkle.controller.integration.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

public final class FlarumIntegrationModels {
    private FlarumIntegrationModels() {
    }

    public record UserDataResponse(
            @Schema(description = "Whether this GitHub account is linked to a Sparkle account.")
            boolean bound,
            @Schema(description = "Normalized numeric GitHub account ID as a string.", pattern = "^[0-9]{1,32}$", example = "12345678")
            String githubUid,
            @Schema(description = "Sparkle account ID as a decimal string. Null when unbound.", nullable = true)
            String btnUserId,
            @Schema(description = "Public profile fields after visibility checks. Null when unbound.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            BasicInfo basicInfo,
            @Schema(description = "Statistics for the configured window. Null when unbound.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            Traffic7d traffic7d,
            @Schema(description = "Public point balance. Null when unbound or hidden by privacy settings.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            Points points,
            @Schema(description = "Public traffic and points rankings, when enabled and visible. Null when unbound.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            Rankings rankings,
            @Schema(description = "Visibility settings the integration must respect. Null when unbound.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            Privacy privacy,
            @Schema(description = "Time Sparkle prepared the response.")
            OffsetDateTime generatedAt
    ) {
        public static UserDataResponse unbound(String githubUid) {
            return new UserDataResponse(
                    false,
                    githubUid,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    OffsetDateTime.now()
            );
        }
    }

    /**
     * Privacy flags that the receiver must honour when rendering the response.
     * Values that the user hides are omitted from the payload entirely; these
     * flags let the client tell "hidden" apart from "not available yet".
     */
    public record Privacy(@Schema(description = "Whether the receiver may display points for this user.")
                          boolean pointsVisible) {
    }

    public record BasicInfo(
            @Schema(description = "Sparkle account ID as a decimal string.")
            String id,
            @Schema(description = "Display name after moderation and privacy rules. Null when hidden.", nullable = true)
            String nickname,
            @Schema(description = "When the account registered with Sparkle.")
            OffsetDateTime registeredAt,
            @Schema(description = "Whether the Sparkle account is currently suspended.")
            boolean banned
    ) {
    }

    public record Traffic7d(
            @Schema(description = "Whether the instance publishes swarm traffic statistics.")
            boolean enabled,
            @Schema(description = "Configured length of the traffic aggregation window in days.")
            int windowDays,
            @Schema(description = "Sent bytes reported by this user's application, as a decimal string.")
            String sentTrafficSelfReport,
            @Schema(description = "Received bytes reported by this user's application, as a decimal string.")
            String receivedTrafficSelfReport,
            @Schema(description = "Sent bytes confirmed by other BTN participants, as a decimal string.")
            String sentTrafficOtherAck,
            @Schema(description = "Received bytes confirmed by other BTN participants, as a decimal string.")
            String receivedTrafficOtherAck,
            @Schema(description = "Time of the latest statistics refresh. Null if no refresh is available.", nullable = true)
            OffsetDateTime lastUpdatedAt
    ) {
    }

    public record Points(@Schema(description = "Current balance in bytes, as a decimal string.") String balanceBytes) {
    }

    public record Rankings(
            @Schema(description = "Public traffic ranking. Null when statistics are disabled or unavailable.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            TrafficRanking traffic,
            @Schema(description = "Public points ranking. Null when the user hides their points.",
                    types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
            PointsRanking points
    ) {
    }

    public record TrafficRanking(
            @Schema(description = "One-based place in the traffic ranking.")
            Long rank,
            @Schema(description = "Reported sent bytes for the ranking window, as a decimal string.")
            String sentTrafficSelfReport,
            @Schema(description = "Reported received bytes for the ranking window, as a decimal string.")
            String receivedTrafficSelfReport,
            @Schema(description = "Confirmed sent bytes for the ranking window, as a decimal string.")
            String sentTrafficOtherAck,
            @Schema(description = "Confirmed received bytes for the ranking window, as a decimal string.")
            String receivedTrafficOtherAck
    ) {
    }

    public record PointsRanking(
            @Schema(description = "One-based place in the points ranking. Null for system accounts excluded from ranking.", nullable = true)
            Long rank,
            @Schema(description = "Current balance in bytes, as a decimal string.")
            String balanceBytes
    ) {
    }
}
