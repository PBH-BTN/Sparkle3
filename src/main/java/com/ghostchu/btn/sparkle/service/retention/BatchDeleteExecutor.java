package com.ghostchu.btn.sparkle.service.retention;

import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Shared chunked batch deletion runner.
 *
 * <p>Guarantees that at most one run per cleanup activity is active at a time while
 * allowing distinct cleanup activities to execute concurrently. Each run drains matching
 * rows in bounded batches (each batch committed independently by its caller) until no
 * matching rows remain, the configured total time budget expires, or application shutdown
 * interrupts the run.</p>
 */
@Component
@Slf4j
public class BatchDeleteExecutor {
    public static final int DEFAULT_BATCH_SIZE = 5_000;
    public static final long DEFAULT_MAX_DURATION_MS = 28_800_000L;
    public static final long DEFAULT_BATCH_DELAY_MS = 100L;

    private final Supplier<Policy> policySupplier;
    private final LongSupplier nanoClock;
    private final Sleeper sleeper;
    private final ConcurrentMap<String, AtomicBoolean> activeActivities = new ConcurrentHashMap<>();
    private final Set<Thread> activeThreads = ConcurrentHashMap.newKeySet();
    private volatile boolean shuttingDown;

    @Autowired
    public BatchDeleteExecutor(BtnRuntimeConfigService configService) {
        this(
                () -> new Policy(
                        configService.intValue("retention", "cleanupBatchSize"),
                        configService.longValue("retention", "cleanupMaxDurationMs"),
                        configService.longValue("retention", "cleanupBatchDelayMs")
                ),
                System::nanoTime,
                Thread::sleep
        );
    }

    public BatchDeleteExecutor(Supplier<Policy> policySupplier, LongSupplier nanoClock, Sleeper sleeper) {
        this.policySupplier = policySupplier;
        this.nanoClock = nanoClock;
        this.sleeper = sleeper;
    }

    public static BatchDeleteExecutor withDefaults() {
        return new BatchDeleteExecutor(
                () -> new Policy(DEFAULT_BATCH_SIZE, DEFAULT_MAX_DURATION_MS, DEFAULT_BATCH_DELAY_MS),
                System::nanoTime,
                millis -> {}
        );
    }

    @EventListener(ContextClosedEvent.class)
    public void onShutdown() {
        shuttingDown = true;
        for (Thread thread : activeThreads) {
            thread.interrupt();
        }
    }

    public Policy currentPolicy() {
        Policy raw = policySupplier.get();
        if (raw == null) {
            return new Policy(DEFAULT_BATCH_SIZE, DEFAULT_MAX_DURATION_MS, DEFAULT_BATCH_DELAY_MS);
        }
        return new Policy(
                Math.clamp(raw.batchSize(), 1, 50_000),
                Math.max(1_000L, raw.maxDurationMs()),
                Math.clamp(raw.batchDelayMs(), 0L, 60_000L)
        );
    }

    public boolean isRunning(String activityKey) {
        AtomicBoolean flag = activeActivities.get(activityKey);
        return flag != null && flag.get();
    }

    public ExecutionResult deleteAll(String activityKey, IntUnaryOperator batchDeleter) {
        return execute(activityKey, context -> context.deleteUntilExhausted(batchDeleter));
    }

    public ExecutionResult execute(String activityKey, Consumer<RunContext> work) {
        if (activityKey == null || activityKey.isBlank()) {
            throw new IllegalArgumentException("Cleanup activity key is required");
        }
        AtomicBoolean lock = activeActivities.computeIfAbsent(activityKey, ignored -> new AtomicBoolean());
        if (!lock.compareAndSet(false, true)) {
            log.info("Skipping cleanup activity '{}' because another run is already in progress", activityKey);
            return ExecutionResult.skippedAlreadyRunning();
        }
        Thread current = Thread.currentThread();
        activeThreads.add(current);
        try {
            Policy policy = currentPolicy();
            RunContext context = new RunContext(policy, nanoClock, sleeper, () -> shuttingDown);
            work.accept(context);
            return new ExecutionResult(
                    false,
                    context.totalDeleted(),
                    context.batchesExecuted(),
                    context.timeLimitReached(),
                    context.interrupted()
            );
        } finally {
            activeThreads.remove(current);
            lock.set(false);
        }
    }

    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    public record Policy(int batchSize, long maxDurationMs, long batchDelayMs) {}

    public record ExecutionResult(
            boolean alreadyRunning,
            long totalDeleted,
            int batchesExecuted,
            boolean timeLimitReached,
            boolean interrupted
    ) {
        public static ExecutionResult skippedAlreadyRunning() {
            return new ExecutionResult(true, 0, 0, false, false);
        }
    }

    public static final class RunContext {
        private final Policy policy;
        private final LongSupplier nanoClock;
        private final Sleeper sleeper;
        private final Supplier<Boolean> shutdownCheck;
        private final long deadlineNanos;
        private long totalDeleted;
        private int batchesExecuted;
        private boolean timeLimitReached;
        private boolean interrupted;

        private RunContext(
                Policy policy,
                LongSupplier nanoClock,
                Sleeper sleeper,
                Supplier<Boolean> shutdownCheck
        ) {
            this.policy = policy;
            this.nanoClock = nanoClock;
            this.sleeper = sleeper;
            this.shutdownCheck = shutdownCheck;
            this.deadlineNanos = nanoClock.getAsLong() + TimeUnit.MILLISECONDS.toNanos(policy.maxDurationMs());
        }

        public int batchSize() {
            return policy.batchSize();
        }

        public long totalDeleted() {
            return totalDeleted;
        }

        public int batchesExecuted() {
            return batchesExecuted;
        }

        public boolean timeLimitReached() {
            return timeLimitReached;
        }

        public boolean interrupted() {
            return interrupted;
        }

        public boolean canContinue() {
            if (Boolean.TRUE.equals(shutdownCheck.get()) || Thread.currentThread().isInterrupted()) {
                interrupted = true;
                return false;
            }
            if (nanoClock.getAsLong() >= deadlineNanos) {
                timeLimitReached = true;
                return false;
            }
            return true;
        }

        public long deleteUntilExhausted(IntUnaryOperator batchDeleter) {
            long deletedInStep = 0;
            while (canContinue()) {
                int deleted = batchDeleter.applyAsInt(policy.batchSize());
                if (deleted <= 0) {
                    break;
                }
                deletedInStep += deleted;
                totalDeleted += deleted;
                batchesExecuted++;
                if (deleted < policy.batchSize()) {
                    break;
                }
                if (!canContinue()) {
                    break;
                }
                pauseBetweenBatches();
            }
            return deletedInStep;
        }

        private void pauseBetweenBatches() {
            long delayMs = policy.batchDelayMs();
            if (delayMs <= 0) {
                return;
            }
            long remainingNanos = deadlineNanos - nanoClock.getAsLong();
            if (remainingNanos <= 0) {
                timeLimitReached = true;
                return;
            }
            long sleepMs = Math.min(delayMs, TimeUnit.NANOSECONDS.toMillis(remainingNanos));
            if (sleepMs <= 0) {
                return;
            }
            try {
                sleeper.sleep(sleepMs);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                interrupted = true;
            }
        }
    }
}
