package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.mapper.AdminStorageMapper.SqlRelation;
import com.ghostchu.btn.sparkle.mapper.DataRetentionMapper;
import com.ghostchu.btn.sparkle.service.retention.RetentionFilterCompiler.CompiledPredicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Executes compiled retention predicates in bounded batches per TimescaleDB chunk or
 * daily time window.
 *
 * <p>For TimescaleDB {@code ban_history} hypertable chunks, uncompressed chunks are
 * deleted directly against the chunk relation using {@code ctid} (single-pass, zero
 * index lookup, zero parent-hypertable planning). Compressed chunks are skipped by
 * default to avoid TimescaleDB's tuple decompression amplification and 15-index write
 * stalls; when explicitly enabled, each compressed chunk with matching rows is
 * decompressed once, drained with fast {@code ctid} batches, and recompressed.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataRetentionCleanupExecutor {
    private static final long FALLBACK_WINDOW_DAYS = 1;

    private final DataRetentionMapper dataRetentionMapper;

    public record CleanupSummary(long deletedRows, int droppedChunks, int skippedCompressedChunks) {
        public boolean hasWork() {
            return deletedRows > 0 || droppedChunks > 0;
        }
    }

    public record TimeWindow(OffsetDateTime start, OffsetDateTime end) {}

    public record HypertableChunk(
            String schema,
            String name,
            OffsetDateTime rangeStart,
            OffsetDateTime rangeEnd,
            boolean compressed
    ) {
        public String qualified() {
            return new SqlRelation(schema, name).getQualified();
        }
    }

    public CleanupSummary executeRules(
            TargetType targetType,
            List<RetentionRuleView> enabledRules,
            OffsetDateTime now,
            BatchDeleteExecutor.RunContext context
    ) {
        return executeRules(targetType, enabledRules, now, context, false);
    }

    public CleanupSummary executeRules(
            TargetType targetType,
            List<RetentionRuleView> enabledRules,
            OffsetDateTime now,
            BatchDeleteExecutor.RunContext context,
            boolean includeCompressedChunks
    ) {
        long deletedTotal = 0;
        int droppedChunksTotal = 0;
        int skippedCompressedTotal = 0;
        for (int index = 0; index < enabledRules.size() && context.canContinue(); index++) {
            RetentionRuleView rule = enabledRules.get(index);
            List<FilterNode> longerHigherPriority = new ArrayList<>();
            for (int prev = 0; prev < index; prev++) {
                RetentionRuleView higher = enabledRules.get(prev);
                if (higher.retentionMs() > rule.retentionMs()) {
                    longerHigherPriority.add(higher.filterExpression());
                }
            }
            CompiledPredicate predicate = RetentionFilterCompiler.compileWithExclusions(
                    targetType,
                    rule.filterExpression(),
                    longerHigherPriority
            );
            if (predicate.matchNone()) {
                continue;
            }
            OffsetDateTime cutoff = now.minus(rule.retentionMs(), ChronoUnit.MILLIS);
            CleanupSummary ruleSummary = targetType == TargetType.BAN_HISTORY
                    ? executeBanHistoryCleanup(cutoff, predicate, context, includeCompressedChunks)
                    : new CleanupSummary(executeSwarmTrackerCleanup(cutoff, predicate, context), 0, 0);
            deletedTotal += ruleSummary.deletedRows();
            droppedChunksTotal += ruleSummary.droppedChunks();
            skippedCompressedTotal += ruleSummary.skippedCompressedChunks();
            if (ruleSummary.hasWork() || ruleSummary.skippedCompressedChunks() > 0) {
                log.info("Retention rule '{}' (id={}, target={}) removed {} rows, dropped {} chunks, skipped {} compressed chunks older than {}",
                        rule.name(), rule.id(), targetType, ruleSummary.deletedRows(),
                        ruleSummary.droppedChunks(), ruleSummary.skippedCompressedChunks(), cutoff);
            }
        }
        return new CleanupSummary(deletedTotal, droppedChunksTotal, skippedCompressedTotal);
    }

    public CleanupSummary executeBanHistoryCleanup(
            OffsetDateTime cutoff,
            CompiledPredicate predicate,
            BatchDeleteExecutor.RunContext context,
            boolean includeCompressedChunks
    ) {
        if (predicate.matchNone() || !context.canContinue()) {
            return new CleanupSummary(0, 0, 0);
        }
        int droppedChunks = 0;
        if (predicate.matchAll()) {
            droppedChunks = dropBanHistoryChunksBefore(cutoff);
        }
        if (!context.canContinue()) {
            return new CleanupSummary(0, droppedChunks, 0);
        }

        List<HypertableChunk> chunks = findBanHistoryChunks(cutoff);
        if (chunks != null) {
            long deletedRows = 0;
            int skippedCompressed = 0;
            for (HypertableChunk chunk : chunks) {
                if (!context.canContinue()) {
                    break;
                }
                if (chunk.compressed()) {
                    if (!includeCompressedChunks) {
                        skippedCompressed++;
                        continue;
                    }
                    deletedRows += cleanCompressedChunk(chunk, cutoff, predicate, context);
                } else {
                    String qualifiedChunk = chunk.qualified();
                    deletedRows += context.deleteUntilExhausted(limit ->
                            deleteChunkByCtidBatch(qualifiedChunk, cutoff, predicate, limit)
                    );
                }
            }
            return new CleanupSummary(deletedRows, droppedChunks, skippedCompressed);
        }

        // Plain non-hypertable fallback
        List<TimeWindow> windows = buildDailyWindows("public.ban_history", "populate_time", cutoff);
        long deletedRows = 0;
        for (TimeWindow window : windows) {
            if (!context.canContinue()) {
                break;
            }
            deletedRows += context.deleteUntilExhausted(limit ->
                    deleteBanHistoryWindowBatch(window.start(), window.end(), cutoff, predicate, limit)
            );
        }
        return new CleanupSummary(deletedRows, droppedChunks, 0);
    }

    public long executeSwarmTrackerCleanup(
            OffsetDateTime cutoff,
            CompiledPredicate predicate,
            BatchDeleteExecutor.RunContext context
    ) {
        if (predicate.matchNone() || !context.canContinue()) {
            return 0;
        }
        List<TimeWindow> windows = buildDailyWindows("public.swarm_tracker", "last_time_seen", cutoff);
        long deletedRows = 0;
        for (TimeWindow window : windows) {
            if (!context.canContinue()) {
                break;
            }
            deletedRows += context.deleteUntilExhausted(limit ->
                    deleteSwarmTrackerWindowBatch(window.start(), window.end(), cutoff, predicate, limit)
            );
        }
        return deletedRows;
    }

    private long cleanCompressedChunk(
            HypertableChunk chunk,
            OffsetDateTime cutoff,
            CompiledPredicate predicate,
            BatchDeleteExecutor.RunContext context
    ) {
        String qualifiedChunk = chunk.qualified();
        if (!chunkHasMatchingRow(qualifiedChunk, cutoff, predicate)) {
            return 0;
        }
        if (!context.canContinue()) {
            return 0;
        }
        log.info("Decompressing ban_history chunk {} ({}..{}) for conditional retention cleanup",
                qualifiedChunk, chunk.rangeStart(), chunk.rangeEnd());
        dataRetentionMapper.decompressChunk(qualifiedChunk);
        try {
            return context.deleteUntilExhausted(limit ->
                    deleteChunkByCtidBatch(qualifiedChunk, cutoff, predicate, limit)
            );
        } finally {
            try {
                log.info("Recompressing ban_history chunk {} after conditional retention cleanup", qualifiedChunk);
                dataRetentionMapper.compressChunk(qualifiedChunk);
            } catch (Exception exception) {
                log.warn("Unable to recompress ban_history chunk {} immediately (compression policy will retry): {}",
                        qualifiedChunk, exception.getMessage());
            }
        }
    }

    private boolean chunkHasMatchingRow(String qualifiedChunk, OffsetDateTime cutoff, CompiledPredicate predicate) {
        String predicateSql = toMyBatisPredicate(predicate);
        return dataRetentionMapper.chunkHasMatchingRow(
                qualifiedChunk, cutoff, predicateSql, predicate.parameters()) != null;
    }

    public int deleteChunkByCtidBatch(
            String qualifiedChunk,
            OffsetDateTime cutoff,
            CompiledPredicate predicate,
            int limit
    ) {
        if (predicate.matchNone()) {
            return 0;
        }
        String predicateSql = toMyBatisPredicate(predicate);
        return dataRetentionMapper.deleteChunkByCtidBatch(
                qualifiedChunk, cutoff, predicateSql, predicate.parameters(), limit);
    }

    public int deleteBanHistoryWindowBatch(
            OffsetDateTime windowStart,
            OffsetDateTime windowEnd,
            OffsetDateTime cutoff,
            CompiledPredicate predicate,
            int limit
    ) {
        if (predicate.matchNone()) {
            return 0;
        }
        String predicateSql = toMyBatisPredicate(predicate);
        return dataRetentionMapper.deleteBanHistoryWindowBatch(
                windowStart, windowEnd, cutoff, predicateSql, predicate.parameters(), limit);
    }

    public int deleteSwarmTrackerWindowBatch(
            OffsetDateTime windowStart,
            OffsetDateTime windowEnd,
            OffsetDateTime cutoff,
            CompiledPredicate predicate,
            int limit
    ) {
        if (predicate.matchNone()) {
            return 0;
        }
        String predicateSql = toMyBatisPredicate(predicate);
        return dataRetentionMapper.deleteSwarmTrackerWindowBatch(
                windowStart, windowEnd, cutoff, predicateSql, predicate.parameters(), limit);
    }

    private static String toMyBatisPredicate(CompiledPredicate predicate) {
        if (predicate.matchAll()) {
            return null;
        }
        String raw = predicate.sql();
        StringBuilder out = new StringBuilder(raw.length() + 16);
        int idx = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '?') {
                out.append("#{args[").append(idx++).append("]}");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private int dropBanHistoryChunksBefore(OffsetDateTime cutoff) {
        try {
            List<String> dropped = dataRetentionMapper.dropBanHistoryChunksBefore(cutoff);
            return dropped.size();
        } catch (DataAccessException exception) {
            log.debug("Skipping drop_chunks for ban_history (not a hypertable or unavailable): {}",
                    exception.getMostSpecificCause().getMessage());
            return 0;
        }
    }

    private List<HypertableChunk> findBanHistoryChunks(OffsetDateTime cutoff) {
        try {
            return dataRetentionMapper.findBanHistoryChunks(cutoff).stream()
                    .map(row -> new HypertableChunk(
                            row.chunkSchema(),
                            row.chunkName(),
                            row.rangeStart(),
                            row.rangeEnd(),
                            row.compressed()
                    ))
                    .toList();
        } catch (DataAccessException exception) {
            log.debug("Falling back to daily time windows for ban_history cleanup: {}",
                    exception.getMostSpecificCause().getMessage());
            return null;
        }
    }

    private List<TimeWindow> buildDailyWindows(String qualifiedTable, String timeColumn, OffsetDateTime cutoff) {
        OffsetDateTime oldest = dataRetentionMapper.selectMinTimestamp(qualifiedTable, timeColumn, cutoff);
        if (oldest == null || oldest.isAfter(cutoff)) {
            return List.of();
        }
        List<TimeWindow> windows = new ArrayList<>();
        OffsetDateTime cursor = oldest;
        while (!cursor.isAfter(cutoff)) {
            OffsetDateTime next = cursor.plusDays(FALLBACK_WINDOW_DAYS);
            windows.add(new TimeWindow(cursor, next));
            cursor = next;
        }
        return windows;
    }
}
