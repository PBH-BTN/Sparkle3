package com.ghostchu.btn.sparkle.controller.ping.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

@Data
@AllArgsConstructor
@NoArgsConstructor
public final class BtnBan {
    @JsonProperty("ban_at")
    @Schema(description = "Timestamp when the BTN client banned the peer.")
    private Timestamp banAt;
    @JsonProperty("peer_ip")
    @Schema(description = "Observed public IPv4 or IPv6 address of the banned peer.")
    private String peerIp;
    @JsonProperty("peer_port")
    @Schema(description = "Observed remote port.")
    private int peerPort;
    @JsonProperty("peer_id")
    @Schema(description = "Peer ID as reported by the BTN application.")
    private String peerId;
    @JsonProperty("peer_client_name")
    @Schema(description = "BitTorrent client name reported for the remote peer.")
    private String peerClientName;
    @JsonProperty("peer_progress")
    @Schema(description = "Fraction of the torrent downloaded by the remote peer, as reported by the client.")
    private double peerProgress;
    @JsonProperty("peer_flag")
    @Schema(description = "Downloader-specific connection flags reported at the time of the ban.")
    private String peerFlag;
    @JsonProperty("torrent_identifier")
    @Schema(description = "Torrent identifier supplied by the BTN client.")
    private String torrentIdentifier;
    @JsonProperty("torrent_is_private")
    @Schema(description = "Whether the reported torrent is private.")
    private boolean torrentIsPrivate;
    @JsonProperty("torrent_size")
    @Schema(description = "Total torrent size in bytes.")
    private long torrentSize;
    @JsonProperty("from_peer_traffic")
    @Schema(description = "Bytes received from this peer at the time of the ban.")
    private long fromPeerTraffic;
    @JsonProperty("to_peer_traffic")
    @Schema(description = "Bytes sent to this peer at the time of the ban.")
    private long toPeerTraffic;
    @JsonProperty("downloader_progress")
    @Schema(description = "Local downloader's fraction of completed torrent content.")
    private double downloaderProgress;
    @JsonProperty("module")
    @Schema(description = "BTN client module that triggered the ban.")
    private String module;
    @JsonProperty("rule")
    @Schema(description = "Rule reported by the module as the trigger for the ban.")
    private String rule;
    @JsonProperty("description")
    @Schema(description = "Human-readable reason reported by the BTN client.")
    private String description;
    @JsonProperty("structured_data")
    @Schema(description = "Module-specific structured details encoded as a JSON string.")
    private String structuredData;
    @JsonProperty("extensions")
    @Schema(description = "Supported BitTorrent extensions reported for the peer.")
    private List<String> extensions;
    @JsonIgnore
    private Map<String, Object> parsedStructuredData;
}
