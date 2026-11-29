package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.ghostchu.btn.sparkle.controller.ui.banhistory.dto.BanHistoryQueryDto;
import com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.dto.ClientDiscoveryQueryDto;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerQueryDto;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;
import java.util.UUID;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

public final class DataExportModels {
    private DataExportModels() {
    }

    public enum Category {
        @Schema(description = "Ban history rows matching the export filters.")
        BANS,
        @Schema(description = "Discovered client records matching the export filters.")
        CLIENTS,
        @Schema(description = "Swarm observations matching the export filters.")
        SWARM,
        @Schema(description = "Traffic statistics for the caller.")
        TRAFFIC,
        @Schema(description = "Recent BTN submissions from applications owned by the caller.")
        SUBMISSIONS
    }

    public record ExportRequest(
            @Schema(description = "Dataset to export.", requiredMode = REQUIRED) Category category,
            @Schema(description = """
                    The JSON object is limited to 8192 characters. For BANS, CLIENTS and SWARM use the corresponding
                    search request fields. For TRAFFIC omit the filters or send an empty object. For SUBMISSIONS
                    use type (bans, clients or swarm) and days (1, 3 or 7) to change the default.
                    """, anyOf = {BanHistoryQueryDto.class, ClientDiscoveryQueryDto.class, SwarmTrackerQueryDto.class,
                    SubmissionFilter.class})
            Map<String, Object> filters,
            @Schema(description = "Language for export notifications. Values beginning with en select English. Other values select Chinese.")
            String language
    ) {
    }

    public record SubmissionFilter(
            @Schema(description = "Submission dataset.", allowableValues = {"bans", "clients", "swarm"},
                    defaultValue = "bans") String type,
            @Schema(description = "Rolling window in days.", allowableValues = {"1", "3", "7"},
                    defaultValue = "3") Integer days
    ) {
        public SubmissionFilter {
            type = type == null ? "bans" : type;
            days = days == null ? 3 : days;
        }
    }

    public record ExportOptions(
            @Schema(description = "Remaining export requests for the current UTC day.", minimum = "0")
            int slotsAvailable,
            @Schema(description = "Localized limits and usage information supplied by the deployment.")
            String prompt
    ) {
    }

    public record AcceptedExport(@Schema(description = "Identifier of the queued export.", format = "uuid") UUID id) {
    }

    public record Settings(
            @Schema(description = "Maximum number of rows in one export.")
            Integer maxRows,
            @Schema(description = "Maximum archive size in MiB.")
            Integer maxFileMiB,
            @Schema(description = "Hours before the archive expires.")
            Integer retentionHours,
            @Schema(description = "Download speed limit in megabits per second.")
            Integer downloadMbps,
            @Schema(description = "Number of exports an eligible account can request per day.")
            Integer dailySlots,
            @Schema(description = "Archive storage pool size in MiB. Must be at least maxFileMiB.")
            Integer poolMiB,
            @Schema(description = "Chinese user-facing export instructions.")
            String promptZh,
            @Schema(description = "English user-facing export instructions.")
            String promptEn
    ) {
        public long maxBytes() {
            return maxFileMiB.longValue() * 1_048_576;
        }

        public long poolBytes() {
            return poolMiB.longValue() * 1_048_576;
        }
    }
}
