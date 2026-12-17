package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@Service
@RequiredArgsConstructor
@Slf4j
public class BanHistoryRetentionService {
    public static final String TASK_ID = "ban-history-data-retention";

    private final DataRetentionRuleService ruleService;
    private final DataRetentionCleanupExecutor cleanupExecutor;
    private final BatchDeleteExecutor batchDeleteExecutor;

    @MonitoredScheduledTask(
            id = TASK_ID,
            group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.ban-history-data-retention.name",
            descriptionKey = "admin.tasks.items.ban-history-data-retention.description",
            expression = "${sparkle.ping.sync-banhistory.data-retention-cron}"
    )
    public void cronDataRetentionCleanup() {
        List<RetentionRuleView> enabledRules = ruleService.listEnabled(TargetType.BAN_HISTORY);
        if (enabledRules.isEmpty()) {
            MonitoredTaskOutcome.skipped("No enabled ban history retention rules");
            return;
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        var droppedChunks = new AtomicInteger();
        var result = batchDeleteExecutor.execute(TASK_ID, ctx -> {
            var summary = cleanupExecutor.executeRules(TargetType.BAN_HISTORY, enabledRules, now, ctx);
            droppedChunks.addAndGet(summary.droppedChunks());
        });
        if (result.alreadyRunning()) {
            MonitoredTaskOutcome.skipped("Ban history retention cleanup is already running");
            return;
        }
        if (result.totalDeleted() == 0 && droppedChunks.get() == 0) {
            MonitoredTaskOutcome.skipped("No ban history records matched retention rules");
            return;
        }
        log.info("Completed ban history retention cleanup: deleted {} records, dropped {} chunks across {} batches (timeLimitReached={}, interrupted={})",
                result.totalDeleted(), droppedChunks.get(), result.batchesExecuted(), result.timeLimitReached(), result.interrupted());
    }
}
