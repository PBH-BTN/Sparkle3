package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.ConditionOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.FilterNode;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.LogicOperator;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.mapper.DataRetentionMapper;
import com.ghostchu.btn.sparkle.mapper.DataRetentionMapper.HypertableChunkRow;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;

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
    void deletesUncompressedChunksDirectlyByCtidAndSkipsCompressedChunksByDefault() {
        var mapper = mock(DataRetentionMapper.class);
        var rules = mock(DataRetentionRuleService.class);
        var cleanupExecutor = new DataRetentionCleanupExecutor(mapper);
        var batchExecutor = new BatchDeleteExecutor(
                () -> new BatchDeleteExecutor.Policy(100, 60_000, 0),
                System::nanoTime,
                millis -> {}
        );
        var service = new BanHistoryRetentionService(rules, cleanupExecutor, batchExecutor);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var uncompressedChunk = new HypertableChunkRow(
                "_timescaledb_internal", "_hyper_3_200_chunk", now.minusDays(10), now.minusDays(9), false
        );
        var compressedChunk = new HypertableChunkRow(
                "_timescaledb_internal", "_hyper_3_147_chunk", now.minusDays(40), now.minusDays(39), true
        );
        when(mapper.findBanHistoryChunks(any(OffsetDateTime.class)))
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
        when(mapper.deleteChunkByCtidBatch(anyString(), any(OffsetDateTime.class), any(), anyList(), anyInt()))
                .thenReturn(0, 100, 25);

        service.cronDataRetentionCleanup();

        var chunkCaptor = ArgumentCaptor.forClass(String.class);
        var predicateCaptor = ArgumentCaptor.forClass(String.class);
        verify(mapper, times(3)).deleteChunkByCtidBatch(
                chunkCaptor.capture(), any(OffsetDateTime.class), predicateCaptor.capture(), anyList(), anyInt());
        for (String chunk : chunkCaptor.getAllValues()) {
            assertEquals("\"_timescaledb_internal\".\"_hyper_3_200_chunk\"", chunk);
        }
        verify(mapper, never()).decompressChunk(anyString());
        assertTrue(predicateCaptor.getAllValues().get(0).contains("module_name = #{args[0]}"));
        assertTrue(predicateCaptor.getAllValues().get(1).contains("IS NOT TRUE"));
    }

    @Test
    void decompressesAndRecompressesCompressedChunksOnlyWhenEnabledAndMatchingRowsExist() {
        var mapper = mock(DataRetentionMapper.class);
        var rules = mock(DataRetentionRuleService.class);
        var btnConfig = mock(BtnRuntimeConfigService.class);
        when(btnConfig.booleanValue("retention", "cleanupIncludeCompressedChunks")).thenReturn(true);

        var cleanupExecutor = new DataRetentionCleanupExecutor(mapper);
        var service = new BanHistoryRetentionService(rules, cleanupExecutor, BatchDeleteExecutor.withDefaults(), btnConfig);

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var matchingCompressed = new HypertableChunkRow(
                "_timescaledb_internal", "_hyper_3_147_chunk", now.minusDays(40), now.minusDays(39), true
        );
        var emptyCompressed = new HypertableChunkRow(
                "_timescaledb_internal", "_hyper_3_148_chunk", now.minusDays(39), now.minusDays(38), true
        );
        when(mapper.findBanHistoryChunks(any(OffsetDateTime.class)))
                .thenReturn(List.of(matchingCompressed, emptyCompressed));

        var rule = new RetentionRuleView(
                1L, TargetType.BAN_HISTORY, "Trim Xunlei", true, 1, 3L * 86_400_000L,
                FilterNode.group(LogicOperator.AND, List.of(
                        FilterNode.condition("peer_id", ConditionOperator.PREFIX, "-XL00", true)
                )),
                now, now
        );
        when(rules.listEnabled(TargetType.BAN_HISTORY)).thenReturn(List.of(rule));
        when(mapper.chunkHasMatchingRow(eq("\"_timescaledb_internal\".\"_hyper_3_147_chunk\""), any(), any(), anyList()))
                .thenReturn(1);
        when(mapper.chunkHasMatchingRow(eq("\"_timescaledb_internal\".\"_hyper_3_148_chunk\""), any(), any(), anyList()))
                .thenReturn(null);
        when(mapper.deleteChunkByCtidBatch(eq("\"_timescaledb_internal\".\"_hyper_3_147_chunk\""), any(), any(), anyList(), anyInt()))
                .thenReturn(120);

        service.cronDataRetentionCleanup();

        var inOrder = inOrder(mapper);
        inOrder.verify(mapper).decompressChunk("\"_timescaledb_internal\".\"_hyper_3_147_chunk\"");
        inOrder.verify(mapper).deleteChunkByCtidBatch(eq("\"_timescaledb_internal\".\"_hyper_3_147_chunk\""), any(), any(), anyList(), anyInt());
        inOrder.verify(mapper).compressChunk("\"_timescaledb_internal\".\"_hyper_3_147_chunk\"");
        verify(mapper, never()).decompressChunk("\"_timescaledb_internal\".\"_hyper_3_148_chunk\"");
    }

    @Test
    void dropsWholeChunksForUnprotectedMatchAllRule() {
        var mapper = mock(DataRetentionMapper.class);
        var rules = mock(DataRetentionRuleService.class);
        var cleanupExecutor = new DataRetentionCleanupExecutor(mapper);
        var service = new BanHistoryRetentionService(rules, cleanupExecutor, BatchDeleteExecutor.withDefaults());

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var matchAllRule = new RetentionRuleView(
                1L, TargetType.BAN_HISTORY, "Drop all older than 7d", true, 1, 7L * 86_400_000L,
                FilterNode.matchAll(), now, now
        );
        when(rules.listEnabled(TargetType.BAN_HISTORY)).thenReturn(List.of(matchAllRule));
        when(mapper.dropBanHistoryChunksBefore(any(OffsetDateTime.class)))
                .thenReturn(List.of("_timescaledb_internal._hyper_1_1_chunk"));
        when(mapper.findBanHistoryChunks(any(OffsetDateTime.class))).thenReturn(List.of());

        var execution = mock(TaskStatusService.TaskExecution.class);
        try (var outcome = new MonitoredTaskOutcome()) {
            service.cronDataRetentionCleanup();
            outcome.finish(execution);
        }

        verify(mapper).dropBanHistoryChunksBefore(any(OffsetDateTime.class));
        verify(execution, never()).skipped(anyString());
    }

    @Test
    void fallsBackToDailyTimeWindowsWhenTimescaleChunkCatalogIsUnavailable() {
        var mapper = mock(DataRetentionMapper.class);
        var rules = mock(DataRetentionRuleService.class);
        var cleanupExecutor = new DataRetentionCleanupExecutor(mapper);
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
        when(mapper.findBanHistoryChunks(any(OffsetDateTime.class)))
                .thenThrow(new DataAccessResourceFailureException("not a hypertable"));
        when(mapper.selectMinTimestamp(eq("public.ban_history"), eq("populate_time"), any(OffsetDateTime.class)))
                .thenReturn(now.minusDays(9));
        when(mapper.deleteBanHistoryWindowBatch(any(), any(), any(), any(), anyList(), anyInt()))
                .thenReturn(15, 0, 5);

        service.cronDataRetentionCleanup();

        verify(mapper, times(3)).deleteBanHistoryWindowBatch(any(), any(), any(), any(), anyList(), anyInt());
    }
}
