package com.ghostchu.btn.sparkle.service.retention;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class BatchDeleteExecutorTest {

    @Test
    void drainsAllBatchesWithConfiguredBatchSizeAndInterBatchDelay() {
        var clock = new AtomicLong(0);
        List<Long> sleeps = new ArrayList<>();
        var executor = new BatchDeleteExecutor(
                () -> new BatchDeleteExecutor.Policy(500, 60_000, 250),
                clock::get,
                millis -> {
                    sleeps.add(millis);
                    clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(millis));
                }
        );

        var remaining = new AtomicInteger(1250);
        var result = executor.deleteAll("activity-a", limit -> {
            assertEquals(500, limit);
            int take = Math.min(limit, remaining.get());
            remaining.addAndGet(-take);
            return take;
        });

        assertFalse(result.alreadyRunning());
        assertFalse(result.timeLimitReached());
        assertFalse(result.interrupted());
        assertEquals(1250, result.totalDeleted());
        assertEquals(3, result.batchesExecuted());
        assertEquals(List.of(250L, 250L), sleeps);
    }

    @Test
    void enforcesMaxTotalDurationAcrossBatches() {
        var clock = new AtomicLong(0);
        var executor = new BatchDeleteExecutor(
                () -> new BatchDeleteExecutor.Policy(5000, 1000, 200),
                clock::get,
                millis -> clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(millis))
        );

        var result = executor.deleteAll("activity-budget", limit -> {
            clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(350));
            return limit;
        });

        assertTrue(result.timeLimitReached());
        assertEquals(2, result.batchesExecuted());
        assertEquals(10_000, result.totalDeleted());
    }

    @Test
    void preventsConcurrentRunsOfSameActivityWhileAllowingDistinctActivities() throws Exception {
        var executor = BatchDeleteExecutor.withDefaults();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);

        Thread first = Thread.ofVirtual().start(() -> executor.execute("same-activity", ctx -> {
            entered.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }));

        assertTrue(entered.await(5, TimeUnit.SECONDS));
        assertTrue(executor.isRunning("same-activity"));

        var overlapped = executor.deleteAll("same-activity", limit -> 1);
        assertTrue(overlapped.alreadyRunning());
        assertEquals(0, overlapped.totalDeleted());

        var otherActivity = executor.deleteAll("other-activity", limit -> 42);
        assertFalse(otherActivity.alreadyRunning());
        assertEquals(42, otherActivity.totalDeleted());

        release.countDown();
        first.join(5_000);
        assertFalse(executor.isRunning("same-activity"));
    }

    @Test
    void stopsCleanlyOnShutdown() {
        var executor = BatchDeleteExecutor.withDefaults();
        var batches = new AtomicInteger();

        var result = executor.deleteAll("shutdown-activity", limit -> {
            if (batches.incrementAndGet() == 2) {
                executor.onShutdown();
            }
            return limit;
        });

        assertTrue(result.interrupted());
        assertEquals(2, result.batchesExecuted());
    }
}
