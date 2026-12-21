package com.ghostchu.btn.sparkle.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Component
@Slf4j
@RequiredArgsConstructor
public class IpTagRefreshListener {
    private final IpTagSubscriptions subscriptions;
    private final ConcurrentMap<Long, Boolean> pending = new ConcurrentHashMap<>();

    public Set<Long> activeIds() {
        return Set.copyOf(pending.keySet());
    }

    @TransactionalEventListener
    public void afterCommit(IpTagService.RefreshRequested event) {
        long id = event.tagId();
        // A save during a download needs one more pass with the latest source list.
        if (pending.put(id, true) != null) return;
        Thread.startVirtualThread(() -> {
            do {
                pending.put(id, false);
                try {
                    subscriptions.refreshTag(id);
                } catch (RuntimeException error) {
                    log.warn("IP tag {} refresh failed ({})", id, error.getClass().getSimpleName());
                }
            } while (!pending.remove(id, false));
        });
    }
}
