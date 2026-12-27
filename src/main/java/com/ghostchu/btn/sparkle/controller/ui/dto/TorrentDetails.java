package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public record TorrentDetails(
        @Schema(description = "Anonymous torrent identifier supplied by the client.")
        String identifier,
        @Schema(description = "Torrent size in bytes as a decimal string.", nullable = true)
        String size,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "Torrent tags, only returned to administrators and moderators.")
        List<String> tags
) {}
