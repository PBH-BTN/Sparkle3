package com.ghostchu.btn.sparkle.controller.ui.banhistory.dto;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.IpTag;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import com.ghostchu.btn.sparkle.controller.ui.dto.TorrentDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * Ban History Response DTO
 * Used for displaying ban history records in UI
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class BanHistoryResponseDto {
    @Schema(description = "Ban record ID.")
    private Long id;
    @Schema(description = "Time the ban was observed.")
    private OffsetDateTime populateTime;
    @Schema(description = "ID of the BTN application reporting this ban.")
    private Long userappId;
    @Schema(description = "Whether the reporting BTN application is currently suspended.", nullable = true)
    private Boolean userappSuspended;
    @Schema(description = "Sparkle torrent ID. A decimal string when stringifyLongs is enabled.", oneOf = {Long.class, String.class})
    private Object torrentId;
    @Schema(description = "Anonymous torrent metadata for display.", nullable = true)
    private TorrentDetails torrentDetails;
    @Schema(description = "IPv4 or IPv6 address of the banned peer.",
            implementation = String.class, nullable = true, example = "192.0.2.42")
    private String peerIp;

    @Schema(description = "Tags covering this peer address")
    private java.util.List<IpTag> ipTags;
    @Schema(description = "Port reported for the peer connection.")
    private Integer peerPort;
    @Schema(description = "BitTorrent peer ID.", nullable = true)
    private String peerId;
    @Schema(description = "Name reported for the peer client.", nullable = true)
    private String peerClientName;
    @Schema(description = "Peer completion ratio from 0 to 1.")
    private Double peerProgress;
    @Schema(description = "Connection flags supplied by the reporting client.", nullable = true)
    private String peerFlags;
    @Schema(description = "Geolocation associated with the peer address. Null when unavailable.",
            types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
    private IPGeoData peerGeoip;
    @Schema(description = "Reporting client completion ratio from 0 to 1.", nullable = true)
    private Double reporterProgress;
    @Schema(description = "Bytes sent to the remote peer. A decimal string when stringifyLongs is enabled.", oneOf = {Long.class, String.class})
    private Object toPeerTraffic;
    @Schema(description = "Bytes received from the remote peer. A decimal string when stringifyLongs is enabled.", oneOf = {Long.class, String.class})
    private Object fromPeerTraffic;
    @Schema(description = "Module that produced this ban.")
    private String moduleName;
    @Schema(description = "Rule that matched the peer.")
    private String rule;
    @Schema(description = "Human-readable reason supplied with the ban.", nullable = true)
    private String description;
    @Schema(description = "Client-supplied JSON object associated with the ban. Keys and values are defined by the reporting client and rule module. May be empty or null.",
            nullable = true, additionalProperties = Schema.AdditionalPropertiesValue.TRUE)
    private Map<String, Object> structuredData;
    
    public BanHistoryResponseDto(BanHistory entity, boolean stringifyLongs) {
        this(entity, stringifyLongs, null);
    }

    public BanHistoryResponseDto(BanHistory entity, boolean stringifyLongs, IPGeoData hydratedGeoip) {
        this.id = entity.getId();
        this.populateTime = entity.getPopulateTime();
        this.torrentId = stringifyLongs && entity.getTorrentId() != null ? entity.getTorrentId().toString() : entity.getTorrentId();
        this.userappId = entity.getUserappsId();
        this.peerIp = entity.getPeerIp() != null ? entity.getPeerIp().getHostAddress() : null;
        this.peerPort = entity.getPeerPort();
        this.peerId = entity.getPeerId();
        this.peerClientName = entity.getPeerClientName();
        this.peerProgress = entity.getPeerProgress();
        this.peerFlags = entity.getPeerFlags();
        this.peerGeoip = hydratedGeoip;
        this.reporterProgress = entity.getReporterProgress();
        this.toPeerTraffic = stringifyLongs && entity.getToPeerTraffic() != null ? entity.getToPeerTraffic().toString() : entity.getToPeerTraffic();
        this.fromPeerTraffic = stringifyLongs && entity.getFromPeerTraffic() != null ? entity.getFromPeerTraffic().toString() : entity.getFromPeerTraffic();
        this.moduleName = entity.getModuleName();
        this.rule = entity.getRule();
        this.description = entity.getDescription();
        this.structuredData = entity.getStructuredData();
    }
}
