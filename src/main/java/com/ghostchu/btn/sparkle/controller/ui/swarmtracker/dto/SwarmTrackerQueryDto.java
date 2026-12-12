package com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto;

import com.ghostchu.btn.sparkle.controller.ui.dto.GeoIpFilter;
import com.ghostchu.btn.sparkle.controller.ui.dto.TextMatchMode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
public class SwarmTrackerQueryDto implements Serializable {
    @Schema(description = "BitTorrent info hash. An unknown hash returns an empty page.")
    private String infoHash;
    @Schema(description = "Exact Sparkle torrent ID, intersected with infoHash if both are present. Also accepts a decimal string.", types = {"integer", "string"})
    private Long torrentId;
    @Schema(description = "Return torrent IDs and byte counts as decimal strings for lossless browser display.")
    private boolean stringifyLongs;
    @Schema(description = "Literal IPv4 or IPv6 address, or CIDR prefix. Matches peer addresses within the given network.", example = "2001:db8::/32")
    private String peerIp;
    @Schema(description = "Match all specified GeoIP fields in this record. Omit to include all locations.")
    private GeoIpFilter geoIp;
    @Schema(description = "Exact peer port.")
    private Integer peerPort;
    @Schema(description = "Case-sensitive literal peer ID. N/A also matches missing values.")
    private String peerId;
    @Schema(description = "Peer ID matching mode. Defaults to substring matching.")
    private TextMatchMode peerIdMatchMode;
    @Schema(description = "Literal client name. N/A also matches missing values.", example = "qBittorrent")
    private String peerClientName;
    @Schema(description = "Case-insensitive when specified. Omit for legacy case-sensitive substring matching.")
    private TextMatchMode peerClientNameMatchMode;
    @Schema(description = "Exact fraction of the torrent completed by the remote peer.")
    private Double peerProgress;
    @Schema(description = "Minimum peer completion fraction, inclusive at the displayed precision (0.01%).", minimum = "0", maximum = "1")
    private Double peerProgressMin;
    @Schema(description = "Maximum peer completion fraction, inclusive at the displayed precision (0.01%).", minimum = "0", maximum = "1")
    private Double peerProgressMax;
    @Schema(description = "Minimum bytes received from the peer. Also accepts a decimal string.", types = {"integer", "string"})
    private Long fromPeerTraffic;
    @Schema(description = "Minimum bytes sent to the peer. Also accepts a decimal string.", types = {"integer", "string"})
    private Long toPeerTraffic;
    @Schema(description = "Case-sensitive literal substring of peer flags. N/A also matches missing values.")
    private String flags;
    @Schema(description = "Inclusive lower bound for the first observation, with UTC offset.", format = "date-time")
    private String firstTimeSeenAfter;
    @Schema(description = "Inclusive upper bound for the first observation, with UTC offset.", format = "date-time")
    private String firstTimeSeenBefore;
    @Schema(description = "Inclusive lower bound for the last observation, with UTC offset.", format = "date-time")
    private String lastTimeSeenAfter;
    @Schema(description = "Inclusive upper bound for the last observation, with UTC offset.", format = "date-time")
    private String lastTimeSeenBefore;
    @Schema(description = "Exact fraction of the torrent completed by the reporting client.")
    private Double userProgress;
    @Schema(description = "Minimum reporting client completion fraction, inclusive at the displayed precision (0.01%).", minimum = "0", maximum = "1")
    private Double userProgressMin;
    @Schema(description = "Maximum reporting client completion fraction, inclusive at the displayed precision (0.01%).", minimum = "0", maximum = "1")
    private Double userProgressMax;
    @Schema(description = "Sort field. Supported fields are torrent_id, peer_ip, peer_port, peer_id, peer_client_name, peer_progress, from_peer_traffic, to_peer_traffic, first_time_seen, last_time_seen and user_progress. Other values use last_time_seen.", defaultValue = "last_time_seen")
    private String sortBy = "last_time_seen";
    @Schema(description = "Use asc or desc. Missing or empty values use descending order.", defaultValue = "desc")
    private String sortOrder = "desc";
    @Schema(description = "One-based page number.", defaultValue = "1")
    private int page = 1;
    @Schema(description = "Requested page size. The maximum effective size is 100. Missing and nonpositive values select 100.", defaultValue = "100")
    private int size = 100;
}
