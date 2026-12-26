package com.ghostchu.btn.sparkle.controller.ping.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.sql.Timestamp;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class BtnSwarm {
    @JsonProperty("torrent_identifier")
    @Schema(description = "Torrent identifier supplied by the BTN client.")
    private String torrentIdentifier;
    @JsonProperty("torrent_is_private")
    @Schema(description = "Whether the reported torrent is private, when known.")
    private Boolean torrentIsPrivate;
    @JsonProperty("torrent_size")
    @Schema(description = "Total torrent size in bytes.")
    private long torrentSize;
    @JsonProperty("downloader")
    @Schema(description = "Local download client that observed the peer.")
    private String downloader;
    @JsonProperty("downloader_progress")
    @Schema(description = "Local downloader's fraction of completed torrent content.")
    private double downloaderProgress;
    @JsonProperty("peer_ip")
    @Schema(description = "Observed public IPv4 or IPv6 address of the remote peer.")
    private String peerIp;
    @JsonProperty("peer_port")
    @Schema(description = "Observed remote port.")
    private int port;
    @JsonProperty("peer_id")
    @Schema(description = "Peer ID as reported by the BTN application.")
    private String peerId;
    @JsonProperty("peer_client_name")
    @Schema(description = "BitTorrent client name reported for the remote peer.")
    private String clientName;
    @JsonProperty("peer_progress")
    @Schema(description = "Fraction of the torrent downloaded by the remote peer, as reported by the client.")
    private double peerProgress;
    @JsonProperty("to_peer_traffic")
    @Schema(description = "Total bytes sent to the peer in the reported observation.")
    private long toPeerTraffic;
    @JsonProperty("to_peer_traffic_offset")
    @Schema(description = "Incremental bytes sent to the peer in the reported observation.")
    private long toPeerTrafficOffset;
    @JsonProperty("from_peer_traffic")
    @Schema(description = "Total bytes received from the peer in the reported observation.")
    private long fromPeerTraffic;
    @JsonProperty("from_peer_traffic_offset")
    @Schema(description = "Incremental bytes received from the peer in the reported observation.")
    private long fromPeerTrafficOffset;
    @JsonProperty("first_time_seen")
    @Schema(description = "Timestamp of the first recorded sighting for this observation.")
    private Timestamp firstTimeSeen;
    @JsonProperty("last_time_seen")
    @Schema(description = "Timestamp of the most recent recorded sighting for this observation.")
    private Timestamp lastTimeSeen;
    @JsonProperty("peer_last_flags")
    @Schema(description = "Downloader-specific connection flags from the most recent sighting.")
    private String peerLastFlags;
    @JsonProperty("extensions")
    @Schema(description = "Supported BitTorrent extensions reported for the peer.")
    private List<String> extensions;
}
