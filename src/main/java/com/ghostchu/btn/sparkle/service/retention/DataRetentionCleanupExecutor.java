package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.mapper.AdminStorageMapper.SqlRelation;
import com.ghostchu.btn.sparkle.service.retention.RetentionFilterCompiler.CompiledPredicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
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

    private final JdbcTemplate jdbc;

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
        jdbc.queryForObject("SELECT decompress_chunk(?::regclass, if_compressed => true)::text",
                String.class, qualifiedChunk);
        try {
            return context.deleteUntilExhausted(limit ->
                    deleteChunkByCtidBatch(qualifiedChunk, cutoff, predicate, limit)
            );
        } finally {
            try {
                log.info("Recompressing ban_history chunk {} after conditional retention cleanup", qualifiedChunk);
                jdbc.queryForObject("SELECT compress_chunk(?::regclass, if_not_compressed => true)::text",
                        String.class, qualifiedChunk);
            } catch (Exception exception) {
                log.warn("Unable to recompress ban_history chunk {} immediately (compression policy will retry): {}",
                        qualifiedChunk, exception.getMessage());
            }
        }
    }

    private boolean chunkHasMatchingRow(String qualifiedChunk, OffsetDateTime cutoff, CompiledPredicate predicate) {
        StringBuilder sql = new StringBuilder("SELECT 1 FROM ")
                .append(qualifiedChunk)
                .append(" WHERE populate_time <= ?");
        List<Object> args = new ArrayList<>(predicate.parameters().size() + 1);
        args.add(cutoff);
        if (!predicate.matchAll()) {
            sql.append(" AND (").append(predicate.sql()).append(')');
            args.addAll(predicate.parameters());
        }
        sql.append(" LIMIT 1");
        return !jdbc.queryForList(sql.toString(), Integer.class, args.toArray()).isEmpty();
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
        StringBuilder sql = new StringBuilder("WITH expired AS (SELECT ctid FROM ")
                .append(qualifiedChunk)
                .append(" WHERE populate_time <= ?");
        List<Object> args = new ArrayList<>(predicate.parameters().size() + 2);
        args.add(cutoff);
        if (!predicate.matchAll()) {
            sql.append(" AND (").append(predicate.sql()).append(')');
            args.addAll(predicate.parameters());
        }
        sql.append(" LIMIT ?) DELETE FROM ")
                .append(qualifiedChunk)
                .append(" h USING expired e WHERE h.ctid = e.ctid");
        args.add(limit);
        return jdbc.update(sql.toString(), args.toArray());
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
        StringBuilder sql = new StringBuilder("""
                WITH expired AS (
                    SELECT ctid FROM public.ban_history
                    WHERE populate_time >= ? AND populate_time < ? AND populate_time <= ?
                """);
        List<Object> args = new ArrayList<>(predicate.parameters().size() + 4);
        args.add(windowStart);
        args.add(windowEnd);
        args.add(cutoff);
        if (!predicate.matchAll()) {
            sql.append(" AND (").append(predicate.sql()).append(')');
            args.addAll(predicate.parameters());
        }
        sql.append("""
                 LIMIT ?
                )
                DELETE FROM public.ban_history h
                USING expired e
                WHERE h.ctid = e.ctid
                """);
        args.add(limit);
        return jdbc.update(sql.toString(), args.toArray());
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
        StringBuilder sql = new StringBuilder("""
                WITH expired AS (
                    SELECT ctid FROM public.swarm_tracker
                    WHERE last_time_seen >= ? AND last_time_seen < ? AND last_time_seen <= ?
                """);
        List<Object> args = new ArrayList<>(predicate.parameters().size() + 4);
        args.add(windowStart);
        args.add(windowEnd);
        args.add(cutoff);
        if (!predicate.matchAll()) {
            sql.append(" AND (").append(predicate.sql()).append(')');
            args.addAll(predicate.parameters());
        }
        sql.append("""
                 LIMIT ?
                 FOR UPDATE SKIP LOCKED
                )
                DELETE FROM public.swarm_tracker s
                USING expired e
                WHERE s.ctid = e.ctid
                """);
        args.add(limit);
        return jdbc.update(sql.toString(), args.toArray());
    }

    private int dropBanHistoryChunksBefore(OffsetDateTime cutoff) {
        try {
            List<String> dropped = jdbc.queryForList("""
                    SELECT drop_chunks('public.ban_history'::regclass, older_than => CAST(? AS timestamptz))::text
                    """, String.class, cutoff);
            return dropped.size();
        } catch (DataAccessException exception) {
            log.debug("Skipping drop_chunks for ban_history (not a hypertable or unavailable): {}",
                    exception.getMostSpecificCause().getMessage());
            return 0;
        }
    }

    private List<HypertableChunk> findBanHistoryChunks(OffsetDateTime cutoff) {
        try {
            return jdbc.query("""
                    SELECT chunk_schema, chunk_name, range_start, range_end, is_compressed
                    FROM timescaledb_information.chunks
                    WHERE hypertable_schema = 'public'
                      AND hypertable_name = 'ban_history'
                      AND range_start <= ?
                    ORDER BY is_compressed ASC, range_start ASC
                    """,
                    (rs, rowNum) -> new HypertableChunk(
                            rs.getString("chunk_schema"),
                            rs.getString("chunk_name"),
                            rs.getObject("range_start", OffsetDateTime.class),
                            rs.getObject("range_end", OffsetDateTime.class),
                            rs.getBoolean("is_compressed")
                    ),
                    cutoff);
        } catch (DataAccessException exception) {
            log.debug("Falling back to daily time windows for ban_history cleanup: {}",
                    exception.getMostSpecificCause().getMessage());
            return null;
        }
    }

    private List<TimeWindow> buildDailyWindows(String qualifiedTable, String timeColumn, OffsetDateTime cutoff) {
        OffsetDateTime oldest = jdbc.queryForObject(
                "SELECT MIN(" + timeColumn + ") FROM " + qualifiedTable + " WHERE " + timeColumn + " <= ?",
                OffsetDateTime.class,
                cutoff
        );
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
