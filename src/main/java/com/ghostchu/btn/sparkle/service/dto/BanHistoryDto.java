package com.ghostchu.btn.sparkle.service.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.controller.ui.dto.TorrentDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.net.InetAddress;
import java.util.Map;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class BanHistoryDto {
    @JsonProperty("id")
    @Schema(description = "Ban observation ID.")
    private Long id;
    @JsonProperty("populate_time")
    @Schema(description = "Ban observation time in Unix epoch milliseconds.")
    private Long populateTime;
    @JsonProperty("torrent")
    @Schema(description = "Sparkle torrent identifier as a decimal string.")
    private String torrent;
    @JsonProperty("torrent_details")
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    @Schema(description = "Anonymous torrent metadata for display.", nullable = true)
    private TorrentDetails torrentDetails;
    @JsonProperty("peer_ip")
    @Schema(description = "IPv4 or IPv6 address of the banned peer.",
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
    @JsonProperty("peer_flags")
    @Schema(description = "Connection flags supplied by the reporting client.", nullable = true)
    private String peerFlags;
    @JsonProperty("reporter_progress")
    @Schema(description = "Reporting client completion ratio from 0 to 1.", nullable = true)
    private Double reporterProgress;
    @JsonProperty("to_peer_traffic")
    @Schema(description = "Bytes sent to the remote peer.")
    private Long toPeerTraffic;
    @JsonProperty("from_peer_traffic")
    @Schema(description = "Bytes received from the remote peer.")
    private Long fromPeerTraffic;
    @JsonProperty("module_name")
    @Schema(description = "Module that produced this ban.")
    private String moduleName;
    @JsonProperty("rule")
    @Schema(description = "Rule that matched the peer.")
    private String rule;
    @JsonProperty("description")
    @Schema(description = "Human-readable reason supplied with the ban.", nullable = true)
    private String description;
    @JsonProperty("structured_data")
    @Schema(description = "Client-supplied JSON object associated with the ban. Keys and values are defined by the reporting client and rule module. May be empty or null.",
            nullable = true, additionalProperties = Schema.AdditionalPropertiesValue.TRUE)
    private Map<String, Object> structuredData;

    public BanHistoryDto(BanHistory banHistory) {
        this.id = banHistory.getId();
        this.torrent = String.valueOf(banHistory.getTorrentId());
        this.populateTime = banHistory.getPopulateTime().toInstant().toEpochMilli();
        this.peerIp = banHistory.getPeerIp();
        this.peerPort = banHistory.getPeerPort();
        this.peerId = banHistory.getPeerId();
        this.peerClientName = banHistory.getPeerClientName();
        this.peerProgress = banHistory.getPeerProgress();
        this.peerFlags = banHistory.getPeerFlags();
        this.reporterProgress = banHistory.getReporterProgress();
        this.toPeerTraffic = banHistory.getToPeerTraffic();
        this.fromPeerTraffic = banHistory.getFromPeerTraffic();
        this.moduleName = banHistory.getModuleName();
        this.rule = banHistory.getRule();
        this.description = banHistory.getDescription();
        this.structuredData = banHistory.getStructuredData();
    }
}
