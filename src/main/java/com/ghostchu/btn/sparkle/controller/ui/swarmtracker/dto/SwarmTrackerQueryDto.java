package com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SwarmTrackerQueryDto implements Serializable {
    @Schema(description = "BitTorrent info hash. An unknown hash returns an empty page.")
    private String infoHash;
    @Schema(description = "Literal IPv4 or IPv6 address, or CIDR prefix. Matches peer addresses within the given network.", example = "2001:db8::/32")
    private String peerIp;
    @Schema(description = "Exact peer port.")
    private Integer peerPort;
    @Schema(description = "Substring of the observed peer ID.")
    private String peerId;
    @Schema(description = "Substring of the peer-reported client name.")
    private String peerClientName;
    @Schema(description = "Exact fraction of the torrent completed by the remote peer.")
    private Double peerProgress;
    @Schema(description = "Minimum cumulative bytes received from the remote peer.")
    private Long fromPeerTraffic;
    @Schema(description = "Minimum cumulative bytes sent to the remote peer.")
    private Long toPeerTraffic;
    @Schema(description = "Substring of the recorded BitTorrent peer flags.")
    private String flags;
    @Schema(description = "Inclusive lower bound for when the peer was first seen. Invalid date-time strings leave this filter unset.", format = "date-time")
    private String firstTimeSeenAfter;
    @Schema(description = "Inclusive lower bound for when the peer was last seen. Invalid date-time strings leave this filter unset.", format = "date-time")
    private String lastTimeSeenAfter;
    @Schema(description = "Exact fraction of the torrent completed by the reporting client.")
    private Double userProgress;
    @Schema(description = "Sort field. Supported fields are torrent_id, peer_ip, peer_port, peer_id, peer_client_name, peer_progress, from_peer_traffic, to_peer_traffic, first_time_seen, last_time_seen and user_progress. Other values use last_time_seen.", defaultValue = "last_time_seen")
    private String sortBy = "last_time_seen";
    @Schema(description = "Use asc or desc. Missing or empty values use descending order.", defaultValue = "desc")
    private String sortOrder = "desc";
    @Schema(description = "One-based page number.", defaultValue = "1")
    private int page = 1;
    @Schema(description = "Requested page size. The maximum effective size is 100. Missing and nonpositive values select 100.", defaultValue = "100")
    private int size = 100;
}
