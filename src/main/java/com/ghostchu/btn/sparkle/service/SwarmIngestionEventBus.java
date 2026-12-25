package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.plugin.api.SwarmIngestionListener;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskKind;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Asynchronous event dispatcher for post-commit swarm tracker ingestion batches.
 * Isolates plugin listener failures from the main BTN syncSwarm transaction path.
 */
@Service
@Slf4j
public class SwarmIngestionEventBus {
    public static final String TASK_ID = "plugin-swarm-ingestion-dispatch";

    private record RegisteredListener(String pluginId, SwarmIngestionListener listener) {
    }

    private final CopyOnWriteArrayList<RegisteredListener> listeners = new CopyOnWriteArrayList<>();
    private final @Nullable TaskStatusService taskStatusService;

    @Autowired
    public SwarmIngestionEventBus(@Autowired(required = false) @Nullable TaskStatusService taskStatusService) {
        this.taskStatusService = taskStatusService;
        if (this.taskStatusService != null) {
            this.taskStatusService.ensure(new TaskDefinition(
                    TASK_ID,
                    TaskGroup.SYNC,
                    TaskKind.ASYNC,
                    "admin.tasks.items.plugin-swarm-ingestion-dispatch.name",
                    "admin.tasks.items.plugin-swarm-ingestion-dispatch.description",
                    TaskScheduleType.EVENT,
                    "",
                    0L,
                    0L,
                    null,
                    true
            ));
        }
    }

    public SwarmIngestionEventBus() {
        this(null);
    }

    public void register(String pluginId, SwarmIngestionListener listener) {
        Objects.requireNonNull(pluginId, "pluginId");
        Objects.requireNonNull(listener, "listener");
        listeners.add(new RegisteredListener(pluginId, listener));
    }

    public void unregisterPlugin(String pluginId) {
        if (pluginId == null) {
            return;
        }
        listeners.removeIf(entry -> pluginId.equals(entry.pluginId()));
    }

    public boolean hasListeners() {
        return !listeners.isEmpty();
    }

    public void dispatchAsync(long userAppId, long userId, List<SwarmTracker> rows) {
        if (listeners.isEmpty() || rows == null || rows.isEmpty()) {
            return;
        }
        List<SwarmTracker> snapshot = List.copyOf(rows);
        List<RegisteredListener> active = List.copyOf(listeners);
        Thread.startVirtualThread(() -> deliver(userAppId, userId, snapshot, active));
    }

    void deliver(long userAppId, long userId, List<SwarmTracker> snapshot, List<RegisteredListener> active) {
        var run = taskStatusService == null ? null : taskStatusService.begin(TASK_ID, "EVENT");
        int failed = 0;
        String lastError = null;
        for (RegisteredListener entry : active) {
            try {
                entry.listener().onSwarmIngested(userAppId, userId, snapshot);
            } catch (Exception e) {
                failed++;
                lastError = e.getMessage();
                log.warn("Swarm ingestion listener for plugin '{}' failed: {}", entry.pluginId(), e.getMessage(), e);
            }
        }
        if (run != null) {
            if (failed > 0) {
                run.failure(failed + " plugin swarm listener(s) failed: " + lastError);
            } else {
                run.success("Dispatched " + snapshot.size() + " swarm rows to "
                        + active.size() + " plugin listener(s)");
            }
        }
    }
}
