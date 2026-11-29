package com.ghostchu.btn.sparkle.controller.ping.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public final class BtnSwarmPeerPing {
    @JsonProperty("swarms")
    @Schema(description = "Peer observations reported by the BTN application in this submission.",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private List<BtnSwarm> swarms;

}
