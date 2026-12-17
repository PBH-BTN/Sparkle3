package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.ConditionOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.LogicOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BanHistoryRetentionServiceTest {

    @Test
    void skipsWhenNoEnabledRulesExist() {
        var rules = mock(DataRetentionRuleService.class);
        var executor = mock(DataRetentionCleanupExecutor.class);
        var service = new BanHistoryRetentionService(rules, executor, BatchDeleteExecutor.withDefaults());
        when(rules.listEnabled(TargetType.BAN_HISTORY)).thenReturn(List.of());

        var execution = mock(TaskStatusService.TaskExecution.class);
        try (var outcome = new MonitoredTaskOutcome()) {
            service.cronDataRetentionCleanup();
            outcome.finish(execution);
        }

        verify(execution).skipped(contains("No enabled"));
        verifyNoInteractions(executor);
    }

    @Test
    @SuppressWarnings("unchecked")
    void executesChunkScopedBatchesWithoutOrderByAndProtectsHigherPriorityLongerRules() {
        var jdbc = mock(JdbcTemplate.class);
        var rules = mock(DataRetentionRuleService.class);
        var cleanupExecutor = new DataRetentionCleanupExecutor(jdbc);
        var batchExecutor = new BatchDeleteExecutor(
                () -> new BatchDeleteExecutor.Policy(100, 60_000, 0),
                System::nanoTime,
                millis -> {}
        );
        var service = new BanHistoryRetentionService(rules, cleanupExecutor, batchExecutor);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var chunk1 = new DataRetentionCleanupExecutor.TimeWindow(now.minusDays(40), now.minusDays(39));
        var chunk2 = new DataRetentionCleanupExecutor.TimeWindow(now.minusDays(10), now.minusDays(9));
        when(jdbc.query(contains("timescaledb_information.chunks"), any(RowMapper.class), any(OffsetDateTime.class)))
                .thenReturn(List.of(chunk1), List.of(chunk1, chunk2));

        var protectRule = new RetentionRuleView(
                1L, TargetType.BAN_HISTORY, "Keep important module 30d", true, 1, 30L * 86_400_000L,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.condition("module_name", ConditionOperator.EQUALS, "ImportantModule", true)
                )),
                now, now
        );
        var trimAllRule = new RetentionRuleView(
                2L, TargetType.BAN_HISTORY, "Trim all others at 7d", true, 2, 7L * 86_400_000L,
                FilterNode.matchAll(),
                now, now
        );
        when(rules.listEnabled(TargetType.BAN_HISTORY)).thenReturn(List.of(protectRule, trimAllRule));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0, 100, 25, 10);

        service.cronDataRetentionCleanup();

        var sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(4)).update(sqlCaptor.capture(), any(Object[].class));
        for (String sql : sqlCaptor.getAllValues()) {
            assertFalse(sql.contains("ORDER BY"), "Chunk delete must not force ORDER BY sort: " + sql);
            assertFalse(sql.contains("FOR UPDATE"), "ban_history delete must not lock compressed chunks: " + sql);
            assertTrue(sql.contains("h.populate_time >= ? AND h.populate_time < ? AND h.populate_time <= ?"),
                    "Outer DELETE must carry chunk time bounds for static chunk pruning: " + sql);
        }
        assertTrue(sqlCaptor.getAllValues().get(0).contains("module_name = ?"));
        assertTrue(sqlCaptor.getAllValues().get(1).contains("IS NOT TRUE"));
        assertTrue(sqlCaptor.getAllValues().get(3).contains("IS NOT TRUE"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void dropsWholeChunksForUnprotectedMatchAllRule() {
        var jdbc = mock(JdbcTemplate.class);
        var rules = mock(DataRetentionRuleService.class);
        var cleanupExecutor = new DataRetentionCleanupExecutor(jdbc);
        var service = new BanHistoryRetentionService(rules, cleanupExecutor, BatchDeleteExecutor.withDefaults());

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var matchAllRule = new RetentionRuleView(
                1L, TargetType.BAN_HISTORY, "Drop all older than 7d", true, 1, 7L * 86_400_000L,
                FilterNode.matchAll(), now, now
        );
        when(rules.listEnabled(TargetType.BAN_HISTORY)).thenReturn(List.of(matchAllRule));
        when(jdbc.queryForList(contains("drop_chunks"), eq(String.class), any(OffsetDateTime.class)))
                .thenReturn(List.of("_timescaledb_internal._hyper_1_1_chunk"));
        when(jdbc.query(contains("timescaledb_information.chunks"), any(RowMapper.class), any(OffsetDateTime.class)))
                .thenReturn(List.of());

        var execution = mock(TaskStatusService.TaskExecution.class);
        try (var outcome = new MonitoredTaskOutcome()) {
            service.cronDataRetentionCleanup();
            outcome.finish(execution);
        }

        verify(jdbc).queryForList(contains("drop_chunks"), eq(String.class), any(OffsetDateTime.class));
        verify(execution, never()).skipped(anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void fallsBackToDailyTimeWindowsWhenTimescaleChunkCatalogIsUnavailable() {
        var jdbc = mock(JdbcTemplate.class);
        var rules = mock(DataRetentionRuleService.class);
        var cleanupExecutor = new DataRetentionCleanupExecutor(jdbc);
        var service = new BanHistoryRetentionService(rules, cleanupExecutor, BatchDeleteExecutor.withDefaults());

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var rule = new RetentionRuleView(
                1L, TargetType.BAN_HISTORY, "Trim client", true, 1, 7L * 86_400_000L,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.condition("peer_id", ConditionOperator.PREFIX, "-XL", true)
                )),
                now, now
        );
        when(rules.listEnabled(TargetType.BAN_HISTORY)).thenReturn(List.of(rule));
        when(jdbc.query(contains("timescaledb_information.chunks"), any(RowMapper.class), any(OffsetDateTime.class)))
                .thenThrow(new DataAccessResourceFailureException("not a hypertable"));
        when(jdbc.queryForObject(contains("SELECT MIN(populate_time)"), eq(OffsetDateTime.class), any(OffsetDateTime.class)))
                .thenReturn(now.minusDays(9));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(15, 0, 5);

        service.cronDataRetentionCleanup();

        verify(jdbc, times(3)).update(contains("populate_time >= ? AND populate_time < ?"), any(Object[].class));
    }
}
