package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class SubmissionModels {
    private SubmissionModels() {}

    public record SubmissionPage(
            @Schema(description = "Submission records on the selected page.")
            List<SubmissionRecord> records,
            @Schema(description = "One-based page number returned by the server.")
            long current,
            @Schema(description = "Maximum number of records on the selected page.")
            long size,
            @Schema(description = "Total matching submissions across all pages.")
            long total,
            @Schema(description = "Total number of pages for this query.")
            long pages
    ) {
    }

    @Data
    public static class SubmissionRecord {
        @Schema(description = "Dataset-specific ID for this submission, encoded as a string.")
        private String id;
        @Schema(description = "Name of the BTN application that submitted the record.", nullable = true)
        private String application;
        @Schema(description = "Timestamp used to sort records in the current dataset.")
        private OffsetDateTime submittedAt;
        @Schema(description = "BitTorrent peer ID reported with the submission.", nullable = true)
        private String peerId;
        @Schema(description = "Remote client name reported with the submission.", nullable = true)
        private String clientName;
        @Schema(description = "Ban module, when this record represents a ban.", nullable = true)
        private String moduleName;
        @Schema(description = "Client discovery classification, when available.", nullable = true)
        private String clientType;
        @Schema(description = "Client version from a discovery record.", nullable = true)
        private String clientVersion;
        @Schema(description = "Sparkle torrent identifier as a decimal string, when available.", nullable = true)
        private String torrentId;
        @Schema(description = "Anonymous torrent metadata for display.", nullable = true)
        private TorrentDetails torrentDetails;
        @Schema(description = "Bytes reported uploaded, as a decimal string.", nullable = true)
        private String uploaded;
        @Schema(description = "Bytes reported downloaded, as a decimal string.", nullable = true)
        private String downloaded;
        @Schema(description = "Ban observation time.", nullable = true)
        private OffsetDateTime populateTime;
        @Schema(description = "IPv4 or IPv6 address of the peer, when available.",
                implementation = String.class, nullable = true, example = "192.0.2.42")
        private String peerIp;
        @Schema(description = "Port of the peer connection.", nullable = true)
        private Integer peerPort;
        @Schema(description = "Peer completion ratio from 0 to 1.", nullable = true)
        private Double peerProgress;
        @Schema(description = "Reporting client completion ratio from 0 to 1.", nullable = true)
        private Double reporterProgress;
        @Schema(description = "Connection flags reported by the BTN application.", nullable = true)
        private String flags;
        @Schema(description = "Geolocation associated with the peer address. Null when unavailable.",
                types = {"object", "null"}, schemaResolution = Schema.SchemaResolution.INLINE)
        private IPGeoData peerGeoip;
        @JsonIgnore
        private StoredPeerGeoIp storedPeerGeoip;
        @Schema(description = "Rule that matched a banned peer.", nullable = true)
        private String rule;
        @Schema(description = "Human-readable reason supplied with the ban.", nullable = true)
        private String description;
        @Schema(description = "Client-supplied ban metadata whose keys and arbitrary JSON values are defined by the reporter and rule module. Null for other submission types or when metadata is unavailable.",
                nullable = true, additionalProperties = Schema.AdditionalPropertiesValue.TRUE)
        private Map<String, Object> structuredData;
        @Schema(description = "First swarm observation time.", nullable = true)
        private OffsetDateTime firstTimeSeen;
        @Schema(description = "Most recent swarm observation time.", nullable = true)
        private OffsetDateTime lastTimeSeen;
        @Schema(description = "Reporting client completion ratio for a swarm observation.", nullable = true)
        private Double userProgress;
    }
}
