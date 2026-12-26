package com.ghostchu.btn.sparkle.service.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.controller.ui.dto.TorrentDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.net.InetAddress;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class SwarmTrackerDto {
    @JsonProperty("id")
    @Schema(description = "Swarm observation ID.")
    private Long id;
    @JsonProperty("torrent")
    @Schema(description = "Sparkle torrent identifier as a decimal string.")
    private String torrent;
    @JsonProperty("torrent_details")
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    @Schema(description = "Anonymous torrent metadata for display.", nullable = true)
    private TorrentDetails torrentDetails;
    @JsonProperty("peer_ip")
    @Schema(description = "IPv4 or IPv6 address of the observed peer.",
            implementation = String.class, nullable = true, example = "192.0.2.42")
    private InetAddress peerIp;
    @JsonProperty("peer_port")
    @Schema(description = "Port reported for the peer connection.")
    private Integer peerPort;
    @JsonProperty("peer_id")
    @Schema(description = "BitTorrent peer ID.", nullable = true)
    private String peerId;
    @JsonProperty("peer_client_name")
    @Schema(description = "Name reported for the peer client.", nullable = true)
    private String peerClientName;
    @JsonProperty("peer_progress")
    @Schema(description = "Peer completion ratio from 0 to 1.")
    private Double peerProgress;
    @JsonProperty("from_peer_traffic")
    @Schema(description = "Cumulative bytes received from the remote peer.")
    private Long fromPeerTraffic;
    @JsonProperty("to_peer_traffic")
    @Schema(description = "Cumulative bytes sent to the remote peer.")
    private Long toPeerTraffic;
    @JsonProperty("from_peer_traffic_offset")
    @Schema(description = "Carry-over received-byte count from prior observations.")
    private Long fromPeerTrafficOffset;
    @JsonProperty("to_peer_traffic_offset")
    @Schema(description = "Carry-over sent-byte count from prior observations.")
    private Long toPeerTrafficOffset;
    @JsonProperty("flags")
    @Schema(description = "Connection flags reported by the BTN application.", nullable = true)
    private String flags;
    @JsonProperty(value = "first_time_seen")
    @Schema(description = "First observation time in Unix epoch milliseconds.")
    private Long firstTimeSeen;
    @JsonProperty(value = "last_time_seen")
    @Schema(description = "Most recent observation time in Unix epoch milliseconds.")
    private Long lastTimeSeen;
    @JsonProperty("user_progress")
    @Schema(description = "Reporting client completion ratio from 0 to 1.")
    private double userProgress;

    public SwarmTrackerDto(SwarmTracker swarmTracker) {
        this.id = swarmTracker.getId();
        this.torrent = String.valueOf(swarmTracker.getTorrentId());
        this.peerIp = swarmTracker.getPeerIp();
        this.peerPort = swarmTracker.getPeerPort();
        this.peerId = swarmTracker.getPeerId();
        this.peerClientName = swarmTracker.getPeerClientName();
        this.peerProgress = swarmTracker.getPeerProgress();
        this.fromPeerTraffic = swarmTracker.getFromPeerTraffic();
        this.toPeerTraffic = swarmTracker.getToPeerTraffic();
        this.fromPeerTrafficOffset = swarmTracker.getFromPeerTrafficOffset();
        this.toPeerTrafficOffset = swarmTracker.getToPeerTrafficOffset();
        this.flags = swarmTracker.getFlags();
        this.firstTimeSeen = swarmTracker.getFirstTimeSeen().toInstant().toEpochMilli();
        this.lastTimeSeen = swarmTracker.getLastTimeSeen().toInstant().toEpochMilli();
        this.userProgress = swarmTracker.getUserProgress();
    }
}
