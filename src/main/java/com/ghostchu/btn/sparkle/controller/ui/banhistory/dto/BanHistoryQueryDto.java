package com.ghostchu.btn.sparkle.controller.ui.banhistory.dto;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonAlias;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Ban History Query DTO
 * Used for filtering ban history records
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class BanHistoryQueryDto {
    @Schema(description = "Inclusive lower bound for the ban occurrence time. Omit for seven days before the current UTC time.")
    @JsonAlias("populateTimeStart")
    private OffsetDateTime populateTimeStart;
    @Schema(description = "Inclusive upper bound for the ban occurrence time. Omit for the current UTC time. The window may span up to three calendar months.")
    @JsonAlias("populateTimeEnd")
    private OffsetDateTime populateTimeEnd;
    @Schema(description = "Exact Sparkle torrent identifier.")
    private Long torrentId;
    @Schema(description = "Literal IPv4 or IPv6 address, or CIDR prefix. Matches peer addresses within the given network.", example = "192.0.2.0/24")
    private String peerIp;
    @Schema(description = "Exact peer port.")
    private Integer peerPort;
    @Schema(description = "Prefix of the peer ID.")
    private String peerId;
    @Schema(description = "Prefix of the peer-reported client name.")
    private String peerClientName;
    @Schema(description = "Exact ban module name. Obtain available values from GET /api/banhistory/options.")
    private String moduleName;
    @Schema(description = "Prefix of the reported rule name.")
    private String rule;
    @Schema(description = "Prefix of the ban description.")
    private String description;
    
    // Pagination
    @Schema(description = "One-based page number. Missing and nonpositive values select the first page.", defaultValue = "1")
    private Integer page = 1;
    @Schema(description = "Requested page size. The maximum effective size is 100. Missing and nonpositive values select 100.", defaultValue = "100")
    private Integer size = 100;
    
    // Sorting
    @Schema(description = "Sort field. Supported fields are populate_time, torrent_id, peer_ip, peer_port, peer_id, peer_client_name, peer_progress, module_name, rule and insert_time. Other values use populate_time.", defaultValue = "populate_time")
    private String sortBy = "populate_time";
    @Schema(description = "Use asc for ascending order. Other values use descending order.", defaultValue = "desc")
    private String sortOrder = "desc";
}
