package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.service.retention.RetentionFilterCompiler.CompiledPredicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Executes compiled retention predicates in bounded batches for ban_history and swarm_tracker.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataRetentionCleanupExecutor {
    private final JdbcTemplate jdbc;

    public long executeRules(
            TargetType targetType,
            List<RetentionRuleView> enabledRules,
            OffsetDateTime now,
            BatchDeleteExecutor.RunContext context
    ) {
        long deletedTotal = 0;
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
            long deletedForRule = context.deleteUntilExhausted(limit ->
                    targetType == TargetType.BAN_HISTORY
                            ? deleteBanHistoryBatch(cutoff, predicate, limit)
                            : deleteSwarmTrackerBatch(cutoff, predicate, limit)
            );
            deletedTotal += deletedForRule;
            if (deletedForRule > 0) {
                log.info("Retention rule '{}' (id={}, target={}) deleted {} records older than {}",
                        rule.name(), rule.id(), targetType, deletedForRule, cutoff);
            }
        }
        return deletedTotal;
    }

    public int deleteBanHistoryBatch(OffsetDateTime cutoff, CompiledPredicate predicate, int limit) {
        if (predicate.matchNone()) {
            return 0;
        }
        StringBuilder sql = new StringBuilder("""
                WITH expired AS (
                    SELECT id, populate_time FROM public.ban_history
                    WHERE populate_time <= ?
                """);
        List<Object> args = new ArrayList<>(predicate.parameters().size() + 2);
        args.add(cutoff);
        if (!predicate.matchAll()) {
            sql.append(" AND (").append(predicate.sql()).append(')');
            args.addAll(predicate.parameters());
        }
        sql.append("""
                 ORDER BY populate_time, id
                 LIMIT ?
                )
                DELETE FROM public.ban_history h
                USING expired e
                WHERE h.id = e.id AND h.populate_time = e.populate_time
                """);
        args.add(limit);
        return jdbc.update(sql.toString(), args.toArray());
    }

    public int deleteSwarmTrackerBatch(OffsetDateTime cutoff, CompiledPredicate predicate, int limit) {
        if (predicate.matchNone()) {
            return 0;
        }
        StringBuilder sql = new StringBuilder("""
                WITH expired AS (
                    SELECT id FROM public.swarm_tracker
                    WHERE last_time_seen <= ?
                """);
        List<Object> args = new ArrayList<>(predicate.parameters().size() + 2);
        args.add(cutoff);
        if (!predicate.matchAll()) {
            sql.append(" AND (").append(predicate.sql()).append(')');
            args.addAll(predicate.parameters());
        }
        sql.append("""
                 ORDER BY last_time_seen, id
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
}
