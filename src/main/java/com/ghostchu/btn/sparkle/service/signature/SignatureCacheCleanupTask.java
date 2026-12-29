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
public class SignatureCacheCleanupTask {
    private final SignatureDiskCache diskCache;

    @Scheduled(fixedDelay = 600_000L, initialDelay = 120_000L)
    @MonitoredScheduledTask(
            id = "signature-cache-cleanup",
            group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.signature-cache-cleanup.name",
            descriptionKey = "admin.tasks.items.signature-cache-cleanup.description",
            scheduleType = TaskScheduleType.FIXED_DELAY,
            intervalMillis = 600_000L,
            initialDelayMillis = 120_000L
    )
    public void cleanup() {
        long removed = diskCache.cleanupExpired();
        if (removed == 0L) {
            MonitoredTaskOutcome.skipped("No expired signature cache files found");
        }
    }
}
