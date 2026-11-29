package com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serializable;
import java.time.OffsetDateTime;

import com.ghostchu.btn.sparkle.entity.SwarmTracker;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SwarmTrackerDto implements Serializable {
    @Schema(description = "Id.")
    private Long id;
    @Schema(description = "Torrent Id.")
    private Long torrentId;
    @Schema(description = "Peer Ip.")
    private String peerIp;
    @Schema(description = "Peer Port.")
    private Integer peerPort;
    @Schema(description = "Peer Id.")
    private String peerId;
    @Schema(description = "Peer Client Name.")
    private String peerClientName;
    @Schema(description = "Peer Progress.")
    private Double peerProgress;
    @Schema(description = "Bytes received from the remote peer.")
    private Long fromPeerTraffic;
    @Schema(description = "Bytes sent to the remote peer.")
    private Long toPeerTraffic;
    @Schema(description = "Flags.")
    private String flags;
    @Schema(description = "First Time Seen as an ISO 8601 date-time.")
    private OffsetDateTime firstTimeSeen;
    @Schema(description = "Last Time Seen as an ISO 8601 date-time.")
    private OffsetDateTime lastTimeSeen;
    @Schema(description = "User Progress.")
    private Double userProgress;

    public SwarmTrackerDto(SwarmTracker swarmTracker) {
        this.id = swarmTracker.getId();
        this.torrentId = swarmTracker.getTorrentId();
        this.peerIp = swarmTracker.getPeerIp() != null ? swarmTracker.getPeerIp().getHostAddress() : null;
        this.peerPort = swarmTracker.getPeerPort();
        this.peerId = swarmTracker.getPeerId();
        this.peerClientName = swarmTracker.getPeerClientName();
        this.peerProgress = swarmTracker.getPeerProgress();
        this.fromPeerTraffic = swarmTracker.getFromPeerTraffic();
        this.toPeerTraffic = swarmTracker.getToPeerTraffic();
        this.flags = swarmTracker.getFlags();
        this.firstTimeSeen = swarmTracker.getFirstTimeSeen();
        this.lastTimeSeen = swarmTracker.getLastTimeSeen();
        this.userProgress = swarmTracker.getUserProgress();
    }
}
