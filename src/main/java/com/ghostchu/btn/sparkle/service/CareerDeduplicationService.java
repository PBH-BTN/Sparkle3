package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.mapper.CareerBatchMapper;
import com.ghostchu.btn.sparkle.service.retention.BatchDeleteExecutor;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

@Service
@Slf4j
public class CareerDeduplicationService {
    public static final String RETENTION_DAYS_KEY = "sparkle.career.dedup-retention-days";
    private static final String CLEANUP_CRON = "0 * * * * *";

    private final DatabaseConfigService config;
    private final CareerBatchMapper mapper;
    private final BatchDeleteExecutor batchDeleteExecutor;

    public CareerDeduplicationService(DatabaseConfigService config, CareerBatchMapper mapper) {
        this(config, mapper, BatchDeleteExecutor.withDefaults());
    }

    @Autowired
    public CareerDeduplicationService(
            DatabaseConfigService config,
            CareerBatchMapper mapper,
            BatchDeleteExecutor batchDeleteExecutor
    ) {
        this.config = config;
        this.mapper = mapper;
        this.batchDeleteExecutor = batchDeleteExecutor;
    }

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
        var eventsRemoved = new AtomicLong();
        var checkpointsRemoved = new AtomicLong();
        // No enclosing transaction: each bounded delete commits before the next batch.
        var result = batchDeleteExecutor.execute("career-deduplication-cleanup", ctx -> {
            eventsRemoved.addAndGet(ctx.deleteUntilExhausted(limit -> mapper.deleteExpiredEvents(cutoff, limit)));
            checkpointsRemoved.addAndGet(ctx.deleteUntilExhausted(limit -> mapper.deleteExpiredCheckpoints(cutoff, limit)));
        });
        if (result.alreadyRunning()) {
            MonitoredTaskOutcome.skipped("Statistics deduplication cleanup is already running");
            return;
        }
        if (eventsRemoved.get() == 0 && checkpointsRemoved.get() == 0) {
            MonitoredTaskOutcome.skipped("No expired statistics deduplication records");
        } else {
            log.info("Removed {} expired career events and {} traffic checkpoints across {} batches (timeLimitReached={})",
                    eventsRemoved.get(), checkpointsRemoved.get(), result.batchesExecuted(), result.timeLimitReached());
        }
    }
}
