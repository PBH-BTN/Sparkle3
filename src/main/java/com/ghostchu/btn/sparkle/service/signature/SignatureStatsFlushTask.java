package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SignatureStatsFlushTask {
    private final SignatureStatsService statsService;

    @Scheduled(fixedDelay = 60_000L, initialDelay = 60_000L)
    @MonitoredScheduledTask(
            id = "signature-stats-flush",
            group = TaskGroup.STATISTICS,
            nameKey = "admin.tasks.items.signature-stats-flush.name",
            descriptionKey = "admin.tasks.items.signature-stats-flush.description",
            scheduleType = TaskScheduleType.FIXED_DELAY,
            intervalMillis = 60_000L,
            initialDelayMillis = 60_000L
    )
    public void flush() {
        int updated = statsService.flushPendingDeltas();
        if (updated == 0) {
            MonitoredTaskOutcome.skipped("No pending signature card counter updates");
        }
    }
}
