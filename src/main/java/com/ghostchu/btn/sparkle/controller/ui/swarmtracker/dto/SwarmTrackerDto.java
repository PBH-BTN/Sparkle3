package com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.IpTag;
import com.ghostchu.btn.sparkle.controller.ui.dto.TorrentDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.Serializable;
import java.time.OffsetDateTime;

import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;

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
    @Schema(description = "ID of the BTN application reporting this observation.", nullable = true)
    private Long userappId;
    @Schema(description = "Whether the reporting BTN application is currently suspended.", nullable = true)
    private Boolean userappSuspended;
    @Schema(description = "Torrent Id. A decimal string when stringifyLongs is enabled.", oneOf = {Long.class, String.class})
    private Object torrentId;
    @Schema(description = "Anonymous torrent metadata for display.", nullable = true)
    private TorrentDetails torrentDetails;
    @Schema(description = "Peer Ip.")
    private String peerIp;

    @Schema(description = "Tags covering this peer address")
    private java.util.List<IpTag> ipTags;
    @Schema(description = "Location, autonomous system and network data at observation time.",
            types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
    private IPGeoData peerGeoip;
    @Schema(description = "Peer Port.")
    private Integer peerPort;
    @Schema(description = "Peer Id.")
    private String peerId;
    @Schema(description = "Peer Client Name.")
    private String peerClientName;
    @Schema(description = "Peer Progress.")
    private Double peerProgress;
    @Schema(description = "Bytes received from the remote peer. A decimal string when stringifyLongs is enabled.", oneOf = {Long.class, String.class})
    private Object fromPeerTraffic;
    @Schema(description = "Bytes sent to the remote peer. A decimal string when stringifyLongs is enabled.", oneOf = {Long.class, String.class})
    private Object toPeerTraffic;
    @Schema(description = "Flags.")
    private String flags;
    @Schema(description = "First Time Seen as an ISO 8601 date-time.")
    private OffsetDateTime firstTimeSeen;
    @Schema(description = "Last Time Seen as an ISO 8601 date-time.")
    private OffsetDateTime lastTimeSeen;
    @Schema(description = "User Progress.")
    private Double userProgress;

    public SwarmTrackerDto(SwarmTracker swarmTracker, boolean stringifyLongs) {
        this(swarmTracker, stringifyLongs, null);
    }

    public SwarmTrackerDto(SwarmTracker swarmTracker, boolean stringifyLongs, IPGeoData hydratedGeoip) {
        this.id = swarmTracker.getId();
        this.userappId = swarmTracker.getUserappsId();
        this.torrentId = stringifyLongs && swarmTracker.getTorrentId() != null ? swarmTracker.getTorrentId().toString() : swarmTracker.getTorrentId();
        this.peerIp = swarmTracker.getPeerIp() != null ? swarmTracker.getPeerIp().getHostAddress() : null;
        this.peerPort = swarmTracker.getPeerPort();
        this.peerGeoip = hydratedGeoip;
        this.peerId = swarmTracker.getPeerId();
        this.peerClientName = swarmTracker.getPeerClientName();
        this.peerProgress = swarmTracker.getPeerProgress();
        this.fromPeerTraffic = stringifyLongs && swarmTracker.getFromPeerTraffic() != null ? swarmTracker.getFromPeerTraffic().toString() : swarmTracker.getFromPeerTraffic();
        this.toPeerTraffic = stringifyLongs && swarmTracker.getToPeerTraffic() != null ? swarmTracker.getToPeerTraffic().toString() : swarmTracker.getToPeerTraffic();
        this.flags = swarmTracker.getFlags();
        this.firstTimeSeen = swarmTracker.getFirstTimeSeen();
        this.lastTimeSeen = swarmTracker.getLastTimeSeen();
        this.userProgress = swarmTracker.getUserProgress();
    }
}
