package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.mapper.CareerBatchMapper;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class CareerDeduplicationService {
    public static final String RETENTION_DAYS_KEY = "sparkle.career.dedup-retention-days";
    private static final String CLEANUP_CRON = "0 * * * * *";
    private static final int BATCH_SIZE = 5000;
    private static final int MAX_BATCHES = 20;

    private final DatabaseConfigService config;
    private final CareerBatchMapper mapper;

    public static boolean validRetentionDays(String value) {
        try {
            int days = Integer.parseInt(value);
            return days >= 7 && days <= 3650;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    public int retentionDays() {
        String value = config.getRawValues(List.of(RETENTION_DAYS_KEY)).getOrDefault(RETENTION_DAYS_KEY, "7");
        String override = config.getExternalOverride(RETENTION_DAYS_KEY, value);
        if (override != null) value = override;
        // Fail closed: invalid configuration must never shorten the deduplication window.
        if (!validRetentionDays(value)) {
            throw new IllegalStateException("Statistics deduplication retention must be between 7 and 3650 whole days");
        }
        return Integer.parseInt(value);
    }

    @Scheduled(cron = CLEANUP_CRON)
    @MonitoredScheduledTask(
            id = "career-deduplication-cleanup",
            group = TaskGroup.MAINTENANCE,
            nameKey = "admin.tasks.items.career-deduplication-cleanup.name",
            descriptionKey = "admin.tasks.items.career-deduplication-cleanup.description",
            expression = CLEANUP_CRON
    )
    public void cleanup() {
        var cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(retentionDays());
        int eventsRemoved = 0;
        int checkpointsRemoved = 0;
        boolean moreEvents = true;
        boolean moreCheckpoints = true;
        // No enclosing transaction: each bounded delete commits before the next batch.
        for (int batch = 0; batch < MAX_BATCHES && (moreEvents || moreCheckpoints); batch++) {
            if (moreEvents) {
                int removed = mapper.deleteExpiredEvents(cutoff, BATCH_SIZE);
                eventsRemoved += removed;
                moreEvents = removed == BATCH_SIZE;
            }
            if (moreCheckpoints) {
                int removed = mapper.deleteExpiredCheckpoints(cutoff, BATCH_SIZE);
                checkpointsRemoved += removed;
                moreCheckpoints = removed == BATCH_SIZE;
            }
        }
        if (eventsRemoved == 0 && checkpointsRemoved == 0) {
            MonitoredTaskOutcome.skipped("No expired statistics deduplication records");
        } else {
            log.info("Removed {} expired career events and {} traffic checkpoints (batch limit reached: events={}, checkpoints={})",
                    eventsRemoved, checkpointsRemoved, moreEvents, moreCheckpoints);
        }
    }
}
