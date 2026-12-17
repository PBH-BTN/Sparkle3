package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@Service
@Slf4j
public class BanHistoryRetentionService {
    public static final String TASK_ID = "ban-history-data-retention";

    private final DataRetentionRuleService ruleService;
    private final DataRetentionCleanupExecutor cleanupExecutor;
    private final BatchDeleteExecutor batchDeleteExecutor;
    private final BtnRuntimeConfigService btnConfigService;

    public BanHistoryRetentionService(
            DataRetentionRuleService ruleService,
            DataRetentionCleanupExecutor cleanupExecutor,
            BatchDeleteExecutor batchDeleteExecutor
    ) {
        this(ruleService, cleanupExecutor, batchDeleteExecutor, null);
    }

    @Autowired
    public BanHistoryRetentionService(
            DataRetentionRuleService ruleService,
            DataRetentionCleanupExecutor cleanupExecutor,
            BatchDeleteExecutor batchDeleteExecutor,
            BtnRuntimeConfigService btnConfigService
    ) {
        this.ruleService = ruleService;
        this.cleanupExecutor = cleanupExecutor;
        this.batchDeleteExecutor = batchDeleteExecutor;
        this.btnConfigService = btnConfigService;
    }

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
        boolean includeCompressedChunks = btnConfigService != null
                && btnConfigService.booleanValue("retention", "cleanupIncludeCompressedChunks");
        var droppedChunks = new AtomicInteger();
        var skippedCompressedChunks = new AtomicInteger();
        var result = batchDeleteExecutor.execute(TASK_ID, ctx -> {
            var summary = cleanupExecutor.executeRules(
                    TargetType.BAN_HISTORY,
                    enabledRules,
                    now,
                    ctx,
                    includeCompressedChunks
            );
            droppedChunks.addAndGet(summary.droppedChunks());
            skippedCompressedChunks.addAndGet(summary.skippedCompressedChunks());
        });
        if (result.alreadyRunning()) {
            MonitoredTaskOutcome.skipped("Ban history retention cleanup is already running");
            return;
        }
        if (result.totalDeleted() == 0 && droppedChunks.get() == 0) {
            String message = skippedCompressedChunks.get() > 0
                    ? "No uncompressed ban history records matched retention rules ("
                    + skippedCompressedChunks.get() + " compressed chunks skipped)"
                    : "No ban history records matched retention rules";
            MonitoredTaskOutcome.skipped(message);
            return;
        }
        log.info("Completed ban history retention cleanup: deleted {} records, dropped {} chunks, skipped {} compressed chunks across {} batches (timeLimitReached={}, interrupted={})",
                result.totalDeleted(), droppedChunks.get(), skippedCompressedChunks.get(),
                result.batchesExecuted(), result.timeLimitReached(), result.interrupted());
    }
}
