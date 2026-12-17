package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.ConditionOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.LogicOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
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
    void deletesUncompressedChunksDirectlyByCtidAndSkipsCompressedChunksByDefault() {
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
        var uncompressedChunk = new DataRetentionCleanupExecutor.HypertableChunk(
                "_timescaledb_internal", "_hyper_3_200_chunk", now.minusDays(10), now.minusDays(9), false
        );
        var compressedChunk = new DataRetentionCleanupExecutor.HypertableChunk(
                "_timescaledb_internal", "_hyper_3_147_chunk", now.minusDays(40), now.minusDays(39), true
        );
        when(jdbc.query(contains("timescaledb_information.chunks"), any(RowMapper.class), any(OffsetDateTime.class)))
                .thenReturn(List.of(uncompressedChunk, compressedChunk));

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
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0, 100, 25);

        service.cronDataRetentionCleanup();

        var sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(3)).update(sqlCaptor.capture(), any(Object[].class));
        for (String sql : sqlCaptor.getAllValues()) {
            assertTrue(sql.contains("\"_timescaledb_internal\".\"_hyper_3_200_chunk\""),
                    "Uncompressed delete must target chunk directly: " + sql);
            assertTrue(sql.contains("SELECT ctid FROM") && sql.contains("WHERE h.ctid = e.ctid"),
                    "Uncompressed chunk delete must use ctid: " + sql);
            assertFalse(sql.contains("ORDER BY"), "Chunk delete must not force ORDER BY sort: " + sql);
            assertFalse(sql.contains("FOR UPDATE"), "Chunk delete must not use FOR UPDATE: " + sql);
        }
        verify(jdbc, never()).queryForObject(contains("decompress_chunk"), eq(String.class), anyString());
        assertTrue(sqlCaptor.getAllValues().get(0).contains("module_name = ?"));
        assertTrue(sqlCaptor.getAllValues().get(1).contains("IS NOT TRUE"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void decompressesAndRecompressesCompressedChunksOnlyWhenEnabledAndMatchingRowsExist() {
        var jdbc = mock(JdbcTemplate.class);
        var rules = mock(DataRetentionRuleService.class);
        var btnConfig = mock(BtnRuntimeConfigService.class);
        when(btnConfig.booleanValue("retention", "cleanupIncludeCompressedChunks")).thenReturn(true);

        var cleanupExecutor = new DataRetentionCleanupExecutor(jdbc);
        var service = new BanHistoryRetentionService(rules, cleanupExecutor, BatchDeleteExecutor.withDefaults(), btnConfig);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var matchingCompressed = new DataRetentionCleanupExecutor.HypertableChunk(
                "_timescaledb_internal", "_hyper_3_147_chunk", now.minusDays(40), now.minusDays(39), true
        );
        var emptyCompressed = new DataRetentionCleanupExecutor.HypertableChunk(
                "_timescaledb_internal", "_hyper_3_148_chunk", now.minusDays(39), now.minusDays(38), true
        );
        when(jdbc.query(contains("timescaledb_information.chunks"), any(RowMapper.class), any(OffsetDateTime.class)))
                .thenReturn(List.of(matchingCompressed, emptyCompressed));

        var rule = new RetentionRuleView(
                1L, TargetType.BAN_HISTORY, "Trim Xunlei", true, 1, 3L * 86_400_000L,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.condition("peer_id", ConditionOperator.PREFIX, "-XL00", true)
                )),
                now, now
        );
        when(rules.listEnabled(TargetType.BAN_HISTORY)).thenReturn(List.of(rule));
        when(jdbc.queryForList(contains("_hyper_3_147_chunk"), eq(Integer.class), any(Object[].class)))
                .thenReturn(List.of(1));
        when(jdbc.queryForList(contains("_hyper_3_148_chunk"), eq(Integer.class), any(Object[].class)))
                .thenReturn(List.of());
        when(jdbc.update(contains("_hyper_3_147_chunk"), any(Object[].class))).thenReturn(120);

        service.cronDataRetentionCleanup();

        var inOrder = inOrder(jdbc);
        inOrder.verify(jdbc).queryForObject(
                contains("decompress_chunk"),
                eq(String.class),
                eq("\"_timescaledb_internal\".\"_hyper_3_147_chunk\"")
        );
        inOrder.verify(jdbc).update(contains("SELECT ctid FROM \"_timescaledb_internal\".\"_hyper_3_147_chunk\""), any(Object[].class));
        inOrder.verify(jdbc).queryForObject(
                contains("compress_chunk"),
                eq(String.class),
                eq("\"_timescaledb_internal\".\"_hyper_3_147_chunk\"")
        );
        verify(jdbc, never()).queryForObject(
                contains("decompress_chunk"),
                eq(String.class),
                eq("\"_timescaledb_internal\".\"_hyper_3_148_chunk\"")
        );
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

        verify(jdbc, times(3)).update(contains("SELECT ctid FROM public.ban_history"), any(Object[].class));
    }
}
