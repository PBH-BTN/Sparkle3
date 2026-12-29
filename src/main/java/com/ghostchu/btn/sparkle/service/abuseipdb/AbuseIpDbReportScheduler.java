package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskKind;
import com.ghostchu.btn.sparkle.service.tasks.TaskManualExecutionService;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

import java.util.concurrent.ScheduledFuture;

@Component
@Slf4j
public class AbuseIpDbReportScheduler {
    public static final String AUTO_BULK_TASK_ID = "abuseipdb-auto-bulk-report";
    public static final String AUTO_SINGLE_TASK_ID = "abuseipdb-auto-single-report";
    public static final String MANUAL_BULK_TASK_ID = AbuseIpDbReportService.MANUAL_BULK_TASK_ID;

    private final TaskScheduler taskScheduler;
    private final AbuseIpDbSettingsService settingsService;
    private final AbuseIpDbReportService reportService;
    private final TaskStatusService taskStatusService;
    private final TaskManualExecutionService manualExecutionService;

    private ScheduledFuture<?> bulkFuture;
    private String bulkSignature;
    private boolean shuttingDown;

    public AbuseIpDbReportScheduler(
            @Qualifier("taskScheduler") TaskScheduler taskScheduler,
            AbuseIpDbSettingsService settingsService,
            AbuseIpDbReportService reportService,
            TaskStatusService taskStatusService,
            TaskManualExecutionService manualExecutionService
    ) {
        this.taskScheduler = taskScheduler;
        this.settingsService = settingsService;
        this.reportService = reportService;
        this.taskStatusService = taskStatusService;
        this.manualExecutionService = manualExecutionService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        taskStatusService.ensure(new TaskDefinition(
                MANUAL_BULK_TASK_ID,
                TaskGroup.SYNC,
                TaskKind.ASYNC,
                "admin.tasks.items.abuseipdb-manual-bulk-report.name",
                "admin.tasks.items.abuseipdb-manual-bulk-report.description",
                TaskScheduleType.EVENT,
                null,
                0,
                0,
                null,
                true
        ));
        manualExecutionService.registerRunner(AUTO_BULK_TASK_ID, () -> runAutoBulk("MANUAL"));
        refreshSchedule();
    }

    @EventListener(ContextClosedEvent.class)
    public synchronized void onClose() {
        shuttingDown = true;
        if (bulkFuture != null) {
            bulkFuture.cancel(false);
            bulkFuture = null;
        }
    }

    public synchronized void refreshSchedule() {
        if (shuttingDown) {
            return;
        }
        AbuseIpDbSettingsService.Settings settings = settingsService.get();
        String cron = settings.autoBulkCron();
        boolean enabled = settings.hasApiKey() && settings.reportEnabled() && settings.autoBulkEnabled();
        String signature = enabled + "|" + cron;

        taskStatusService.configure(new TaskDefinition(
                AUTO_BULK_TASK_ID,
                TaskGroup.SYNC,
                TaskKind.SCHEDULED,
                "admin.tasks.items.abuseipdb-auto-bulk-report.name",
                "admin.tasks.items.abuseipdb-auto-bulk-report.description",
                TaskScheduleType.CRON,
                cron,
                0,
                0,
                null,
                enabled
        ));
        taskStatusService.setManualExecutable(AUTO_BULK_TASK_ID, true);

        if (signature.equals(bulkSignature)) {
            return;
        }
        if (bulkFuture != null) {
            bulkFuture.cancel(false);
            bulkFuture = null;
        }
        bulkSignature = signature;
        if (!enabled) {
            return;
        }
        if (!CronExpression.isValidExpression(cron)) {
            taskStatusService.configurationError(AUTO_BULK_TASK_ID, "Invalid cron expression: " + cron);
            return;
        }
        bulkFuture = taskScheduler.schedule(() -> runAutoBulk("SCHEDULED"), new CronTrigger(cron));
    }

    private void runAutoBulk(String trigger) {
        TaskStatusService.TaskExecution execution = taskStatusService.begin(AUTO_BULK_TASK_ID, trigger);
        try {
            String outcome = reportService.runAutoBulk("MANUAL".equals(trigger));
            if (outcome.startsWith("SKIPPED:")) {
                execution.skipped(outcome.substring("SKIPPED:".length()));
            } else {
                execution.success(outcome.replaceFirst("^SUCCESS:", ""));
            }
        } catch (Exception exception) {
            log.warn("AbuseIPDB auto-bulk task failed", exception);
            execution.failure(exception);
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    @MonitoredScheduledTask(
            id = AUTO_SINGLE_TASK_ID,
            group = TaskGroup.SYNC,
            nameKey = "admin.tasks.items.abuseipdb-auto-single-report.name",
            descriptionKey = "admin.tasks.items.abuseipdb-auto-single-report.description",
            scheduleType = TaskScheduleType.FIXED_DELAY,
            intervalMillis = 60_000,
            initialDelayMillis = 60_000
    )
    public void drainAutoSingleQueue() {
        String outcome = reportService.drainAutoSingleQueue();
        if (outcome.startsWith("SKIPPED:")) {
            MonitoredTaskOutcome.skipped(outcome.substring("SKIPPED:".length()));
        }
    }
}
