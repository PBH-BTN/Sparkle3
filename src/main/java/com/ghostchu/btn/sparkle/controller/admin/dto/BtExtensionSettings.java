package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record BtExtensionSettings(
        @Schema(description = "Display the extension chart") boolean visible,
        @Schema(description = "Allow peer collection on registered nodes") boolean enabled,
        @Schema(description = "Download SQLite catalogs and fill missing sizes") boolean catalog,
        @Schema(description = "Fill missing torrent names", defaultValue = "true") Boolean fillName,
        @Schema(description = "Polling interval in minutes", minimum = "1", maximum = "60") int minutes,
        @Schema(description = "Minimum delay between announcements", minimum = "5", maximum = "3600") int seconds,
        @Schema(description = "Public tracker endpoints") List<String> trackers,
        @Schema(description = "Registered BTN-BNSP nodes") List<Node> nodes,
        @Schema(description = "Max concurrent metadata fetch goroutines", defaultValue = "1024", minimum = "1", maximum = "8192") Integer metadataWorkers,
        @Schema(description = "Max buffered metadata fetch queue size", defaultValue = "4096", minimum = "16", maximum = "65536") Integer metadataQueue,
        @Schema(description = "Max concurrent announce workers", defaultValue = "1", minimum = "1", maximum = "256") Integer announceConcurrency,
        @Schema(description = "Max buffered announce queue size", defaultValue = "256", minimum = "16", maximum = "65536") Integer announceQueue,
        @Schema(description = "Max buffered observed infohash queue size", defaultValue = "4096", minimum = "64", maximum = "65536") Integer observedQueue,
        @Schema(description = "Max candidate peers per DHT announce", defaultValue = "16", minimum = "1", maximum = "256") Integer dhtPeers,
        @Schema(description = "Max candidate peers per tracker announce", defaultValue = "16", minimum = "1", maximum = "256") Integer trackerPeers,
        @Schema(description = "Max concurrent inbound TCP handshake handlers", defaultValue = "256", minimum = "1", maximum = "8192") Integer handshakeConcurrency,
        @Schema(description = "TCP dial timeout in seconds for metadata fetch", defaultValue = "5", minimum = "1", maximum = "60") Integer metadataDialSeconds,
        @Schema(description = "Per-piece read timeout in seconds for metadata fetch", defaultValue = "10", minimum = "1", maximum = "120") Integer metadataPieceSeconds,
        @Schema(description = "Total timeout in seconds for a single metadata fetch", defaultValue = "60", minimum = "5", maximum = "600") Integer metadataTotalSeconds,
        @Schema(description = "Timeout in seconds for each tracker announce", defaultValue = "8", minimum = "1", maximum = "60") Integer trackerTimeoutSeconds,
        @Schema(description = "Timeout in seconds for DHT announce peer discovery", defaultValue = "30", minimum = "5", maximum = "300") Integer dhtAnnounceSeconds,
        @Schema(description = "Timeout in seconds for inbound TCP handshake", defaultValue = "8", minimum = "1", maximum = "60") Integer handshakeTimeoutSeconds
) {
    public BtExtensionSettings {
        // Configurations saved before these switches use sensible defaults.
        if (fillName == null) fillName = true;
        if (metadataWorkers == null) metadataWorkers = 1024;
        if (metadataQueue == null) metadataQueue = 4096;
        if (announceConcurrency == null) announceConcurrency = 1;
        if (announceQueue == null) announceQueue = 256;
        if (observedQueue == null) observedQueue = 4096;
        if (dhtPeers == null) dhtPeers = 16;
        if (trackerPeers == null) trackerPeers = 16;
        if (handshakeConcurrency == null) handshakeConcurrency = 256;
        if (metadataDialSeconds == null) metadataDialSeconds = 5;
        if (metadataPieceSeconds == null) metadataPieceSeconds = 10;
        if (metadataTotalSeconds == null) metadataTotalSeconds = 60;
        if (trackerTimeoutSeconds == null) trackerTimeoutSeconds = 8;
        if (dhtAnnounceSeconds == null) dhtAnnounceSeconds = 30;
        if (handshakeTimeoutSeconds == null) handshakeTimeoutSeconds = 8;
    }

    public BtExtensionSettings(boolean visible, boolean enabled, boolean catalog, Boolean fillName,
                               int minutes, int seconds, List<String> trackers, List<Node> nodes) {
        this(visible, enabled, catalog, fillName, minutes, seconds, trackers, nodes,
                null, null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }

    public record Node(@Schema(description = "Node origin") String url,
                       @Schema(description = "Write only. Leave blank to retain the token for an unchanged origin.",
                               accessMode = Schema.AccessMode.WRITE_ONLY) String token) {}
}
