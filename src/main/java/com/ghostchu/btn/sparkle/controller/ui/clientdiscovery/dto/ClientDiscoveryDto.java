package com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.ghostchu.btn.sparkle.entity.ClientDiscovery;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.OffsetDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ClientDiscoveryDto implements Serializable {
    @Schema(description = "Hash.")
    private Long hash;
    @Schema(description = "Peer Id.")
    private String peerId;
    @Schema(description = "Peer Client Name.")
    private String peerClientName;
    @Schema(description = "Found At as an ISO 8601 date-time.")
    private OffsetDateTime foundAt;
    @Schema(description = "Found Userapps Id.")
    private Long foundUserappsId;
    @Schema(description = "Client Type.")
    private String clientType;
    @Schema(description = "Client Semver.")
    private String clientSemver;
    @Schema(description = "A required feature for the identified client type is missing.")
    private boolean suspicious;

    public ClientDiscoveryDto(ClientDiscovery clientDiscovery) {
        this.suspicious = clientDiscovery.isSuspicious();
        this.hash = clientDiscovery.getHash();
        this.peerId = clientDiscovery.getPeerId();
        this.peerClientName = clientDiscovery.getPeerClientName();
        this.foundAt = clientDiscovery.getFoundAt();
        this.foundUserappsId = clientDiscovery.getFoundUserappsId();
        this.clientType = clientDiscovery.getClientType();
        this.clientSemver = clientDiscovery.getClientSemver();
    }
}
