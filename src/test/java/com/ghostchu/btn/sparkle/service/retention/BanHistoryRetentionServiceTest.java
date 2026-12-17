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
import org.springframework.jdbc.core.JdbcTemplate;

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
    void executesHigherPriorityLongerRuleProtectionAndDeletesInBatches() {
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
        assertTrue(sqlCaptor.getAllValues().get(0).contains("module_name = ?"));
        assertFalse(sqlCaptor.getAllValues().get(0).contains("FOR UPDATE"));
        assertTrue(sqlCaptor.getAllValues().get(1).contains("IS NOT TRUE"));
        assertTrue(sqlCaptor.getAllValues().get(2).contains("IS NOT TRUE"));
    }
}
