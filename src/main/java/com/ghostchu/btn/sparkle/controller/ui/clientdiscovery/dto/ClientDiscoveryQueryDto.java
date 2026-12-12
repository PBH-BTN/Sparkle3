package com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.dto;

import com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
public class ClientDiscoveryQueryDto implements Serializable {
    @Schema(description = "Case-sensitive literal peer ID signature (may be shorter than the reported ID). N/A also matches missing values.")
    private String peerId;
    @Schema(description = "Peer ID matching mode. Defaults to substring matching.")
    private TextMatchMode peerIdMatchMode;
    @Schema(description = "Literal client name. N/A also matches missing values.", example = "qBittorrent")
    private String peerClientName;
    @Schema(description = "Case-insensitive when specified. Omit for legacy case-sensitive substring matching.")
    private TextMatchMode peerClientNameMatchMode;
    @Schema(description = "Exact client classification. Obtain available values from GET /api/clientdiscovery/options.")
    private String clientType;
    @Schema(description = "Literal substring of the detected version. N/A also matches missing values.")
    private String clientSemver;
    @Schema(description = "Sort field. Supported fields are peer_id, peer_client_name, client_type, client_semver and found_at. Other values use found_at.", defaultValue = "found_at")
    private String sortBy = "found_at";
    @Schema(description = "Use asc or desc. Missing or empty values use descending order.", defaultValue = "desc")
    private String sortOrder = "desc";
    @Schema(description = "One-based page number.", defaultValue = "1")
    private int page = 1;
    @Schema(description = "Requested page size. The maximum effective size is 100. Missing and nonpositive values select 20.", defaultValue = "20")
    private int size = 20;
}
