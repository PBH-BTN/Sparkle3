package com.ghostchu.btn.sparkle.controller.ping.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.controller.ping.PingConfigController.ReconfigureAbility;
import com.ghostchu.btn.sparkle.controller.ping.PingHeartbeatController.HeartbeatBtnAbility;
import com.ghostchu.btn.sparkle.controller.ping.PingQueryIpController.IpQueryBtnModule;
import com.ghostchu.btn.sparkle.controller.ping.PingRuleIpController.IpAllowListBtnModule;
import com.ghostchu.btn.sparkle.controller.ping.PingRuleIpController.IpDenyListBtnModule;
import com.ghostchu.btn.sparkle.controller.ping.PingRuleIpController.IpPermissiveListBtnModule;
import com.ghostchu.btn.sparkle.controller.ping.PingRulePeerIdentityController.RulePeerIdentityBtnModule;
import com.ghostchu.btn.sparkle.controller.ping.PingSubmitBansController.SyncBanHistoryBtnAbility;
import com.ghostchu.btn.sparkle.controller.ping.PingSwarmController.SwarmSyncBtnAbility;
import com.ghostchu.btn.sparkle.service.btnability.SparkleBtnAbility;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class BtnConfig {
    @JsonProperty("min_protocol_version")
    @Schema(description = "Lowest supported BTN protocol version.", minimum = "1", example = "20")
    private int minProtocolVersion;
    @JsonProperty("max_protocol_version")
    @Schema(description = "Highest supported BTN protocol version.", minimum = "1", example = "20")
    private int maxProtocolVersion;
    @JsonProperty("ability")
    @Schema(description = "Enabled BTN capabilities keyed by their protocol names.", implementation = Capabilities.class)
    private Map<String, SparkleBtnAbility> ability;
    @JsonProperty("proof_of_work_captcha")
    @Schema(description = "Location of the proof-of-work challenge endpoint.")
    private ProofOfWorkConfig proofOfWorkConfig;

    public record Capabilities(
            @JsonProperty("submit_bans") @Schema(description = "Submit BTN ban reports.") SyncBanHistoryBtnAbility submitBans,
            @JsonProperty("submit_swarm") @Schema(description = "Submit BTN swarm observations.") SwarmSyncBtnAbility submitSwarm,
            @Schema(description = "Report a BTN application heartbeat.") HeartbeatBtnAbility heartbeat,
            @JsonProperty("ip_denylist") @Schema(description = "Fetch IP denylist rules.") IpDenyListBtnModule ipDenylist,
            @JsonProperty("ip_allowlist") @Schema(description = "Fetch IP allowlist rules.") IpAllowListBtnModule ipAllowlist,
            @JsonProperty("ip_permissivelist") @Schema(description = "Fetch IP permissive list rules.") IpPermissiveListBtnModule ipPermissivelist,
            @JsonProperty("rule_peer_identity") @Schema(description = "Fetch peer identity rules.") RulePeerIdentityBtnModule rulePeerIdentity,
            @JsonProperty("ip_query") @Schema(description = "Query IP statistics and comments.") IpQueryBtnModule ipQuery,
            @Schema(description = "Refresh BTN protocol configuration.") ReconfigureAbility reconfigure
    ) {
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class ProofOfWorkConfig {
        @JsonProperty("endpoint")
        @Schema(description = "Absolute URL for issuing a BTN proof-of-work challenge.", format = "uri")
        private String endpoint;
    }
}
