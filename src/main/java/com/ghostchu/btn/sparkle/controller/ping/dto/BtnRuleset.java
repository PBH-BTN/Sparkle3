package com.ghostchu.btn.sparkle.controller.ping.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;


import java.util.List;
import java.util.Map;
import java.util.HashMap;

@Data
@AllArgsConstructor
@NoArgsConstructor
public final class BtnRuleset {
    @JsonProperty("version")
    @Schema(description = "Current peer identity ruleset revision, also returned in X-BTN-ContentVersion.")
    private String version;
    @JsonProperty("ip")
    @Schema(description = "Legacy IP rule map. Empty for peer identity rules.")
    private Map<String, List<String>> ipRules = new HashMap<>();
    @JsonProperty("peer_id")
    @Schema(description = "Peer ID rules grouped by category.")
    private Map<String, List<String>> peerIdRules;
    @JsonProperty("client_name")
    @Schema(description = "Remote client-name rules grouped by category.")
    private Map<String, List<String>> clientNameRules;
    @JsonProperty("port")
    @Schema(description = "Remote port rules grouped by category.")
    private Map<String, List<Integer>> portRules;
    @JsonProperty("script")
    @Schema(description = "Text of each rules script, keyed by its category.")
    private Map<String, String> scriptRules;
}
