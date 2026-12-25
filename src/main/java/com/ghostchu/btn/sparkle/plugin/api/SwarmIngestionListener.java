package com.ghostchu.btn.sparkle.plugin.api;

import com.ghostchu.btn.sparkle.entity.SwarmTracker;

import java.util.List;

/**
 * Listener invoked asynchronously on a virtual thread after a batch of {@link SwarmTracker}
 * records has been committed to PostgreSQL.
 */
@FunctionalInterface
public interface SwarmIngestionListener {
    void onSwarmIngested(long userAppId, long userId, List<SwarmTracker> rows);
}
