package com.ghostchu.btn.sparkle.controller.ui.userapp.dto;

import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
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
    @Schema(description = "The public BTN application identifier used by protocol clients.")
    private String appId;
    @Schema(description = "Display name assigned by the application owner.")
    private String comment;
    @Schema(description = "When the resource was created.")
    private OffsetDateTime createdAt;
    @Schema(description = "Most recent recorded activity, if any.")
    private OffsetDateTime lastSeenAt;
    @Schema(description = "Most recent recorded User-Agent, if any.")
    private String lastUserAgent;
    @Schema(description = "When the suspension started. Null when no suspension is reported.")
    private OffsetDateTime bannedAt;
    @Schema(description = "Reason for the reported suspension, when available.")
    private String bannedReason;
    @Schema(description = "Scheduled end of the suspension, if one has been set.")
    private OffsetDateTime unbanAt;
    @Schema(description = "Whether this application participates in BTN Bypass.")
    private Boolean btnBypass;
    @Schema(description = "Recent heartbeat IP addresses for an active BTN Bypass application. Empty when unavailable.")
    private List<String> exemptIps;
    @Schema(description = "Recent heartbeat IP addresses seen in the past hour. Empty when unavailable.")
    private List<String> heartbeatIps;
    @Schema(description = "Whether this application uses the full BTN managed ruleset.")
    private Boolean useManagedRules;
    @Schema(description = "Custom ruleset filter mode when managed rules are disabled (BLACKLIST or WHITELIST).")
    private String ruleFilterMode;
    @Schema(description = "Selected ruleset keys for blacklist or whitelist filtering.")
    private List<String> ruleFilterSets;

    public UserApplicationDto(Userapp userapp, List<String> exemptIps) {
        this(userapp, exemptIps, exemptIps);
    }

    public UserApplicationDto(Userapp userapp, List<String> exemptIps, List<String> heartbeatIps) {
        this.id = userapp.getId();
        this.appId = userapp.getAppId();
        this.comment = userapp.getComment();
        this.createdAt = userapp.getCreatedAt();
        this.lastSeenAt = userapp.getLastSeenAt();
        this.lastUserAgent = userapp.getLastUserAgent();
        if (userapp.isSuspended()) {
            this.bannedAt = userapp.getBannedAt();
            this.bannedReason = userapp.getBannedReason();
            this.unbanAt = userapp.getUnbanAt();
        }
        this.btnBypass = userapp.getBtnBypass();
        this.exemptIps = exemptIps == null ? List.of() : List.copyOf(exemptIps);
        this.heartbeatIps = heartbeatIps == null ? List.of() : List.copyOf(heartbeatIps);
        this.useManagedRules = userapp.getUseManagedRules() == null ? Boolean.TRUE : userapp.getUseManagedRules();
        this.ruleFilterMode = userapp.getRuleFilterMode() == null
                ? RuleSubscriptionService.MODE_BLACKLIST
                : userapp.getRuleFilterMode();
        this.ruleFilterSets = userapp.getRuleFilterSets() == null
                ? List.of()
                : List.copyOf(userapp.getRuleFilterSets());
    }
}
