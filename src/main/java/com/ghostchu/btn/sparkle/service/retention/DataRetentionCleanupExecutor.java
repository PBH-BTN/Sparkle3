package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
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
 * daily time window so queries avoid cross-chunk scans, unnecessary sorting, and
 * compressed-segment write amplification.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataRetentionCleanupExecutor {
    private static final long FALLBACK_WINDOW_DAYS = 1;

    private final JdbcTemplate jdbc;

    public record CleanupSummary(long deletedRows, int droppedChunks) {
        public boolean hasWork() {
            return deletedRows > 0 || droppedChunks > 0;
        }
    }

    public record TimeWindow(OffsetDateTime start, OffsetDateTime end) {}

    public CleanupSummary executeRules(
            TargetType targetType,
            List<RetentionRuleView> enabledRules,
            OffsetDateTime now,
            BatchDeleteExecutor.RunContext context
    ) {
        long deletedTotal = 0;
        int droppedChunksTotal = 0;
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
                    ? executeBanHistoryCleanup(cutoff, predicate, context)
                    : new CleanupSummary(executeSwarmTrackerCleanup(cutoff, predicate, context), 0);
            deletedTotal += ruleSummary.deletedRows();
            droppedChunksTotal += ruleSummary.droppedChunks();
            if (ruleSummary.hasWork()) {
                log.info("Retention rule '{}' (id={}, target={}) removed {} rows and dropped {} chunks older than {}",
                        rule.name(), rule.id(), targetType, ruleSummary.deletedRows(), ruleSummary.droppedChunks(), cutoff);
            }
        }
        return new CleanupSummary(deletedTotal, droppedChunksTotal);
    }

    public CleanupSummary executeBanHistoryCleanup(
            OffsetDateTime cutoff,
            CompiledPredicate predicate,
            BatchDeleteExecutor.RunContext context
    ) {
        if (predicate.matchNone() || !context.canContinue()) {
            return new CleanupSummary(0, 0);
        }
        int droppedChunks = 0;
        if (predicate.matchAll()) {
            droppedChunks = dropBanHistoryChunksBefore(cutoff);
        }
        if (!context.canContinue()) {
            return new CleanupSummary(0, droppedChunks);
        }
        List<TimeWindow> windows = resolveBanHistoryWindows(cutoff);
        long deletedRows = 0;
        for (TimeWindow window : windows) {
            if (!context.canContinue()) {
                break;
            }
            deletedRows += context.deleteUntilExhausted(limit ->
                    deleteBanHistoryWindowBatch(window.start(), window.end(), cutoff, predicate, limit)
            );
        }
        return new CleanupSummary(deletedRows, droppedChunks);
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
                    SELECT id, populate_time FROM public.ban_history
                    WHERE populate_time >= ? AND populate_time < ? AND populate_time <= ?
                """);
        List<Object> args = new ArrayList<>(predicate.parameters().size() + 7);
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
                WHERE h.populate_time >= ? AND h.populate_time < ? AND h.populate_time <= ?
                  AND h.id = e.id AND h.populate_time = e.populate_time
                """);
        args.add(limit);
        args.add(windowStart);
        args.add(windowEnd);
        args.add(cutoff);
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
                    SELECT id FROM public.swarm_tracker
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
                WHERE s.id = e.id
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

    private List<TimeWindow> resolveBanHistoryWindows(OffsetDateTime cutoff) {
        try {
            return jdbc.query("""
                    SELECT range_start, range_end
                    FROM timescaledb_information.chunks
                    WHERE hypertable_schema = 'public'
                      AND hypertable_name = 'ban_history'
                      AND range_start <= ?
                    ORDER BY range_start ASC
                    """,
                    (rs, rowNum) -> new TimeWindow(
                            rs.getObject("range_start", OffsetDateTime.class),
                            rs.getObject("range_end", OffsetDateTime.class)
                    ),
                    cutoff);
        } catch (DataAccessException exception) {
            log.debug("Falling back to daily time windows for ban_history cleanup: {}",
                    exception.getMostSpecificCause().getMessage());
            return buildDailyWindows("public.ban_history", "populate_time", cutoff);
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
