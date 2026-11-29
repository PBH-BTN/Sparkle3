package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class StorageModels {
    private StorageModels() {
    }

    public record PolicyView(
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "After.")
            String after,
            @Schema(description = "After Days.")
            Double afterDays,
            @Schema(description = "Schedule Hours.")
            Double scheduleHours,
            @Schema(description = "Next Start.")
            String nextStart
    ) {
        public static PolicyView disabled() {
            return new PolicyView(false, null, null, null, null);
        }
    }

    public record TableStorageView(
            @Schema(description = "Schema Name.")
            String schemaName,
            @Schema(description = "Table Name.")
            String tableName,
            @Schema(description = "Qualified Name.")
            String qualifiedName,
            @Schema(description = "Hypertable.")
            boolean hypertable,
            @Schema(description = "Compression Enabled.")
            boolean compressionEnabled,
            @Schema(description = "Compression Mode.")
            String compressionMode,
            @Schema(description = "Time Column.")
            String timeColumn,
            @Schema(description = "Time Type.")
            String timeType,
            @Schema(description = "Estimated Rows.")
            long estimatedRows,
            @Schema(description = "Chunks.")
            long chunks,
            @Schema(description = "Compressed Chunks.")
            long compressedChunks,
            @Schema(description = "Heap Bytes.")
            long heapBytes,
            @Schema(description = "Index Bytes.")
            long indexBytes,
            @Schema(description = "Toast Bytes.")
            long toastBytes,
            @Schema(description = "Total Bytes.")
            long totalBytes,
            @Schema(description = "Uncompressed Bytes.")
            long uncompressedBytes,
            @Schema(description = "Compressed Bytes.")
            long compressedBytes,
            @Schema(description = "Segment By.")
            String segmentBy,
            @Schema(description = "Order By.")
            String orderBy,
            @Schema(description = "Compression Policy.")
            PolicyView compressionPolicy,
            @Schema(description = "Retention Policy.")
            PolicyView retentionPolicy,
            @Schema(description = "Whether the two storage policies can be managed through the admin API.")
            boolean policyEditable
    ) {
    }

    public record StorageOverview(
            @Schema(description = "Timescale Version.")
            String timescaleVersion,
            @Schema(description = "Table Count.")
            long tableCount,
            @Schema(description = "Hypertable Count.")
            long hypertableCount,
            @Schema(description = "Total Bytes.")
            long totalBytes,
            @Schema(description = "Uncompressed Bytes.")
            long uncompressedBytes,
            @Schema(description = "Compressed Bytes.")
            long compressedBytes,
            @Schema(description = "Tables.")
            List<TableStorageView> tables
    ) {
    }

    public record BanHistoryDeletePreview(
            @Schema(description = "Cutoff as an ISO 8601 date-time.")
            OffsetDateTime cutoff,
            @Schema(description = "Hypertable.")
            boolean hypertable,
            @Schema(description = "Chunks.")
            long chunks,
            @Schema(description = "Compressed Chunks.")
            long compressedChunks,
            @Schema(description = "Estimated Rows.")
            Long estimatedRows,
            @Schema(description = "Oldest Range Start as an ISO 8601 date-time.")
            OffsetDateTime oldestRangeStart,
            @Schema(description = "Newest Range End as an ISO 8601 date-time.")
            OffsetDateTime newestRangeEnd
    ) {
    }

    public record BanHistoryDeleteResult(
            @Schema(description = "Cutoff as an ISO 8601 date-time.")
            OffsetDateTime cutoff,
            @Schema(description = "Affected Chunks.")
            long affectedChunks,
            @Schema(description = "Deleted Rows.")
            Long deletedRows,
            @Schema(description = "Message.")
            String message
    ) {
    }
}
