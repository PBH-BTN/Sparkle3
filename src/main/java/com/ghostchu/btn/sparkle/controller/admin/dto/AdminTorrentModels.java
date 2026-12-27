package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

public final class AdminTorrentModels {
    private AdminTorrentModels() {}

    public record Row(
            Long id,
            String torrentIdentifier,
            String infoHash,
            String torrentName,
            Long size,
            Boolean privateTorrent,
            OffsetDateTime lastSeenAt,
            String tagsJson
    ) {}

    public record Item(
            @Schema(description = "Torrent ID") long id,
            @Schema(description = "Hashed torrent identifier") String torrentIdentifier,
            @Schema(description = "Plaintext info hash, if recorded") String infoHash,
            @Schema(description = "Torrent name") String torrentName,
            @Schema(description = "Torrent size in bytes") Long size,
            @Schema(description = "Whether the torrent is private") Boolean privateTorrent,
            @Schema(description = "Last seen timestamp") OffsetDateTime lastSeenAt,
            @Schema(description = "Associated classification tags") List<String> tags
    ) {}

    public record Page(
            @Schema(description = "Matching torrents on this page") List<Item> records,
            @Schema(description = "One-based page number") int current,
            @Schema(description = "Maximum records per page") int size,
            @Schema(description = "Total matching torrents") long total,
            @Schema(description = "Configured classifier tags available for selection") List<String> availableTags
    ) {}

    public record UpdateRequest(
            @Schema(description = "Torrent name") String torrentName,
            @Schema(description = "Torrent size in bytes") Long size,
            @Schema(description = "Whether the torrent is private") Boolean privateTorrent,
            @Schema(description = "Associated classification tags") List<String> tags
    ) {}
}
