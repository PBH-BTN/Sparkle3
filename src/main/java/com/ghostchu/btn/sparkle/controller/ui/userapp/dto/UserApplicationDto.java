package com.ghostchu.btn.sparkle.controller.ui.userapp.dto;

import com.ghostchu.btn.sparkle.entity.Userapp;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UserApplicationDto implements Serializable {
    @Schema(description = "Internal numeric application ID. User-facing application paths use appId.")
    private Long id;
    private String appId;
    @Schema(description = "Display name assigned by the application owner.")
    private String comment;
    private OffsetDateTime createdAt;
    private OffsetDateTime lastSeenAt;
    private OffsetDateTime bannedAt;
    private String bannedReason;
    private OffsetDateTime unbanAt;
    @Schema(description = "Whether this application participates in BTN Bypass.")
    private Boolean btnBypass;
    @Schema(description = "Recent heartbeat IP addresses for an active BTN Bypass application. Empty when unavailable.")
    private List<String> exemptIps;

    public UserApplicationDto(Userapp userapp, List<String> exemptIps) {
        this.id = userapp.getId();
        this.appId = userapp.getAppId();
        this.comment = userapp.getComment();
        this.createdAt = userapp.getCreatedAt();
        this.lastSeenAt = userapp.getLastSeenAt();
        if (userapp.isSuspended()) {
            this.bannedAt = userapp.getBannedAt();
            this.bannedReason = userapp.getBannedReason();
            this.unbanAt = userapp.getUnbanAt();
        }
        this.btnBypass = userapp.getBtnBypass();
        this.exemptIps = exemptIps == null ? List.of() : List.copyOf(exemptIps);
    }
}
