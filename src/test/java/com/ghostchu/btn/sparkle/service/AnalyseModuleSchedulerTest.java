package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.points.PointToggleService;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronTrigger;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalyseModuleSchedulerTest {
    @ParameterizedTest
    @CsvSource({"btn-heartbeat-ip-scan, 0 */5 * * * *", "ip-tag-subscriptions, 0 0 * * * *"})
    void replacesCronAndStopsWhenDisabled(String module, String schedule) throws Exception {
        String task = "analysis-" + module;
        var database = mock(DatabaseConfigService.class);
        var config = new AnalyseModuleConfigService(database, null);
        var execution = mock(AnalyseModuleExecutionService.class);
        var scanner = mock(Runnable.class);
        when(execution.moduleIds()).thenReturn(Set.of(module));
        when(execution.runner(module)).thenReturn(scanner);
        var timer = mock(TaskScheduler.class);
        var original = mock(ScheduledFuture.class);
        var updated = mock(ScheduledFuture.class);
        doReturn(original, updated).when(timer).schedule(any(Runnable.class), any(CronTrigger.class));
        var status = new TaskStatusService(new MockEnvironment());
        var scheduler = new AnalyseModuleScheduler(timer, config, execution, mock(PointToggleService.class), status);

        scheduler.initialize();
        assertEquals("CRON " + schedule, status.task(task).schedule());
        assertTrue(status.task(task).manualExecutable());
        assertNotNull(status.task(task).nextRunAt());
        assertThrows(BusinessException.class, () -> config.update(module, Map.of("schedule", "bad"), 1L));

        when(database.getRawValues(anyList())).thenReturn(Map.of("sparkle.analyse." + module + ".schedule", "0 */15 * * * *"));
        config.invalidateCache();
        scheduler.refreshSchedules();
        verify(original).cancel(false);
        assertEquals("CRON 0 */15 * * * *", status.task(task).schedule());
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        doAnswer(invocation -> {
            started.countDown();
            finish.await(5, TimeUnit.SECONDS);
            return null;
        }).when(scanner).run();
        try {
            scheduler.triggerNow(module);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            assertEquals(409, assertThrows(BusinessException.class, () -> scheduler.triggerNow(module))
                    .getStatusCode().value());
        } finally {
            finish.countDown();
        }

        when(database.getRawValues(anyList())).thenReturn(Map.of("sparkle.analyse." + module + ".enabled", "false"));
        config.invalidateCache();
        scheduler.refreshSchedules();
        verify(updated).cancel(false);
        assertNull(status.task(task).nextRunAt());
        assertThrows(BusinessException.class, () -> scheduler.triggerNow(module));
    }

    @Test
    void manualTriggerRunsEnabledModuleAsynchronously() throws Exception {
        AnalyseModuleConfigService configService =
                mock(AnalyseModuleConfigService.class);
        AnalyseModuleExecutionService executionService =
                mock(AnalyseModuleExecutionService.class);
        CountDownLatch started = new CountDownLatch(1);
        when(executionService.runner("manual-test")).thenReturn(started::countDown);
        when(configService.isEnabled("manual-test")).thenReturn(true);
        AnalyseModuleScheduler scheduler = new AnalyseModuleScheduler(
                mock(TaskScheduler.class),
                configService,
                executionService,
                mock(PointToggleService.class),
                new TaskStatusService(new MockEnvironment())
        );

        scheduler.triggerNow("manual-test");

        assertTrue(started.await(2, TimeUnit.SECONDS));
    }

    @Test
    void manualTriggerRejectsDisabledModule() throws Exception {
        AnalyseModuleConfigService configService =
                mock(AnalyseModuleConfigService.class);
        AnalyseModuleExecutionService executionService =
                mock(AnalyseModuleExecutionService.class);
        when(executionService.runner("disabled-test")).thenReturn(() -> {
        });
        when(configService.isEnabled("disabled-test")).thenReturn(false);
        AnalyseModuleScheduler scheduler = new AnalyseModuleScheduler(
                mock(TaskScheduler.class),
                configService,
                executionService,
                mock(PointToggleService.class),
                new TaskStatusService(new MockEnvironment())
        );

        assertThrows(BusinessException.class, () -> scheduler.triggerNow("disabled-test"));
    }

    @Test
    void heavyDbModulesSerializeWhileNonHeavyModuleRunsConcurrently() throws Exception {
        AnalyseModuleConfigService configService = mock(AnalyseModuleConfigService.class);
        AnalyseModuleExecutionService executionService = mock(AnalyseModuleExecutionService.class);
        when(configService.isEnabled(any())).thenReturn(true);
        when(configService.isSerializeHeavyDbTasks()).thenReturn(true);

        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch allowFirstFinish = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CountDownLatch nonHeavyFinished = new CountDownLatch(1);
        AtomicInteger activeHeavy = new AtomicInteger();
        AtomicInteger maxConcurrentHeavy = new AtomicInteger();

        when(executionService.runner("mass-download-monitor")).thenReturn(() -> {
            int current = activeHeavy.incrementAndGet();
            maxConcurrentHeavy.accumulateAndGet(current, Math::max);
            firstStarted.countDown();
            try {
                allowFirstFinish.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                activeHeavy.decrementAndGet();
            }
        });
        when(executionService.runner("gopeeddev-identity-analyse")).thenReturn(() -> {
            int current = activeHeavy.incrementAndGet();
            maxConcurrentHeavy.accumulateAndGet(current, Math::max);
            secondStarted.countDown();
            activeHeavy.decrementAndGet();
        });
        when(executionService.runner("btnbypass-userapps")).thenReturn(nonHeavyFinished::countDown);

        AnalyseModuleScheduler scheduler = new AnalyseModuleScheduler(
                mock(TaskScheduler.class),
                configService,
                executionService,
                mock(PointToggleService.class),
                new TaskStatusService(new MockEnvironment())
        );

        scheduler.triggerNow("mass-download-monitor");
        assertTrue(firstStarted.await(2, TimeUnit.SECONDS));

        scheduler.triggerNow("gopeeddev-identity-analyse");
        scheduler.triggerNow("btnbypass-userapps");

        assertTrue(nonHeavyFinished.await(2, TimeUnit.SECONDS));
        assertEquals(1, activeHeavy.get());
        assertEquals(1, secondStarted.getCount());

        allowFirstFinish.countDown();
        assertTrue(secondStarted.await(2, TimeUnit.SECONDS));
        assertEquals(1, maxConcurrentHeavy.get());
    }

    @Test
    void heavyDbModulesRunConcurrentlyWhenSerializationDisabled() throws Exception {
        AnalyseModuleConfigService configService = mock(AnalyseModuleConfigService.class);
        AnalyseModuleExecutionService executionService = mock(AnalyseModuleExecutionService.class);
        when(configService.isEnabled(any())).thenReturn(true);
        when(configService.isSerializeHeavyDbTasks()).thenReturn(false);

        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CountDownLatch allowFinish = new CountDownLatch(1);
        AtomicInteger activeHeavy = new AtomicInteger();
        AtomicInteger maxConcurrentHeavy = new AtomicInteger();

        when(executionService.runner("mass-download-monitor")).thenReturn(() -> {
            int current = activeHeavy.incrementAndGet();
            maxConcurrentHeavy.accumulateAndGet(current, Math::max);
            firstStarted.countDown();
            try {
                allowFinish.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                activeHeavy.decrementAndGet();
            }
        });
        when(executionService.runner("gopeeddev-identity-analyse")).thenReturn(() -> {
            int current = activeHeavy.incrementAndGet();
            maxConcurrentHeavy.accumulateAndGet(current, Math::max);
            secondStarted.countDown();
            try {
                allowFinish.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                activeHeavy.decrementAndGet();
            }
        });

        AnalyseModuleScheduler scheduler = new AnalyseModuleScheduler(
                mock(TaskScheduler.class),
                configService,
                executionService,
                mock(PointToggleService.class),
                new TaskStatusService(new MockEnvironment())
        );

        try {
            scheduler.triggerNow("mass-download-monitor");
            assertTrue(firstStarted.await(2, TimeUnit.SECONDS));
            scheduler.triggerNow("gopeeddev-identity-analyse");
            assertTrue(secondStarted.await(2, TimeUnit.SECONDS));
            assertEquals(2, maxConcurrentHeavy.get());
        } finally {
            allowFinish.countDown();
        }
    }
}
