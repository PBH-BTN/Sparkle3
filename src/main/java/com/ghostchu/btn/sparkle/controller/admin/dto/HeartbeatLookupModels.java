package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

public final class HeartbeatLookupModels {
    private HeartbeatLookupModels() {
    }

    public record ApplicationMatch(
            @Schema(description = "Public BTN application ID.")
            String appId,
            @Schema(description = "Application comment.")
            String appComment,
            @Schema(description = "Current owner's user ID as a decimal string.")
            String ownerId,
            @Schema(description = "Current owner's nickname.")
            String ownerNickname,
            @Schema(description = "Number of retained heartbeat IP addresses matching the query for this application.")
            long matchedIpCount,
            @Schema(description = "Most recent matching heartbeat.")
            OffsetDateTime lastSeenAt
    ) {
    }

    public record IpMatch(
            @Schema(description = "Retained heartbeat IPv4 or IPv6 address.")
            String ip,
            @Schema(description = "Public BTN application ID.")
            String appId,
            @Schema(description = "Application comment.")
            String appComment,
            @Schema(description = "Current owner's user ID as a decimal string.")
            String ownerId,
            @Schema(description = "Current owner's nickname.")
            String ownerNickname,
            @Schema(description = "First retained heartbeat from this IP address.")
            OffsetDateTime firstSeenAt,
            @Schema(description = "Most recent retained heartbeat from this IP address.")
            OffsetDateTime lastSeenAt
    ) {
    }
}
