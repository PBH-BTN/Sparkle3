package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import io.swagger.v3.oas.annotations.media.Schema;

public final class BanSubmissionModels {
    private BanSubmissionModels() {}

    public record ClearResult(
            @Schema(description = "Deleted.")
            int deleted
        ) {}

    public record AppRank(
            @Schema(description = "The public BTN application identifier used by protocol clients.")
            String appId,
            @Schema(description = "Replay Batches.")
            long replayBatches,
            @Schema(description = "Replays.")
            long replays
        ) {}

    public record Event(@Schema(description = "Id.")
                        String id, @Schema(description = "The public BTN application identifier used by protocol clients.")
                                   String appId, @Schema(description = "Peer Network.")
                                                 String peerNetwork, @Schema(description = "Peer Port.")
                                                                     int peerPort, @Schema(description = "Module Name.")
                                                                                   String moduleName, @Schema(description = "Rule Name.")
                                                                                                      String ruleName,
                        @Schema(description = "First Seen as an ISO 8601 date-time.")
                        OffsetDateTime firstSeen, @Schema(description = "Last Seen as an ISO 8601 date-time.")
                                                  OffsetDateTime lastSeen, @Schema(description = "Peak Windows.")
                                                                           int peakWindows, @Schema(description = "Replays.")
                                                                                            long replays,
                        @Schema(description = "Suppressed.")
                        long suppressed, @Schema(description = "Status.")
                                         String status) {}
}
