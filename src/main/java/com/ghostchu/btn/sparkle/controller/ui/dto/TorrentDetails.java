package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record TorrentDetails(
        @Schema(description = "Anonymous torrent identifier supplied by the client.")
        String identifier,
        @Schema(description = "Torrent size in bytes as a decimal string.", nullable = true)
        String size
) {}
