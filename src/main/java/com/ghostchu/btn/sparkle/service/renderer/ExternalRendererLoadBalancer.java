package com.ghostchu.btn.sparkle.service.renderer;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.entity.ExternalRendererNodeEntity;
import com.ghostchu.btn.sparkle.mapper.ExternalRendererNodeMapper;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererClientException;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererTarget;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Selects external renderer nodes using Laplace-smoothed success-rate-weighted
 * smooth round-robin (SWRR) with circuit-breaker cooldown and automatic failover.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExternalRendererLoadBalancer {
    private static final int WINDOW_SIZE = 50;
    private static final double LAPLACE_PRIOR = 5.0;
    private static final int COOLDOWN_FAILURE_THRESHOLD = 3;
    private static final long BASE_COOLDOWN_MS = 15_000L;
    private static final long MAX_COOLDOWN_MS = 60_000L;
    private static final long NODE_CACHE_TTL_MS = 10_000L;

    private final ExternalRendererNodeMapper nodeMapper;
    private final ExternalRendererClient renderClient;

    private final Map<Long, NodeRuntimeState> states = new ConcurrentHashMap<>();
    private final Object selectionLock = new Object();
    private volatile List<RendererTarget> cachedNodes = List.of();
    private volatile long cacheExpiresAt = 0L;

    public ExternalRenderResult renderWithFailover(ExternalRenderRequest req) throws RendererClientException {
        List<RendererTarget> nodes = loadEnabledNodes();
        if (nodes.isEmpty()) {
            throw new RendererClientException(503, "No external renderer nodes are configured");
        }
        int maxAttempts = Math.min(3, nodes.size());
        Set<Long> attempted = new HashSet<>();
        RendererClientException lastError = null;

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            RendererTarget target = selectNext(nodes, attempted, System.currentTimeMillis());
            if (target == null) {
                break;
            }
            attempted.add(target.id());
            long startedAt = System.currentTimeMillis();
            try {
                boolean useDirectRedirect = req.allowDirectRedirect()
                        && target.deliveryMode() == ExternalRendererDeliveryMode.DIRECT_REDIRECT
                        && req.cacheKey() != null && !req.cacheKey().isBlank();
                ExternalRenderResult result = useDirectRedirect
                        ? renderClient.renderAndStore(target, req)
                        : renderClient.renderProxy(target, req);
                recordSuccess(target.id(), System.currentTimeMillis() - startedAt);
                return result;
            } catch (RendererClientException ex) {
                recordFailure(target.id(), System.currentTimeMillis());
                lastError = ex;
                log.warn("External renderer node id={} name={} failed (HTTP {}): {}",
                        target.id(), target.name(), ex.statusCode(), ex.getMessage());
            }
        }
        throw lastError != null ? lastError : new RendererClientException(503, "All external renderer nodes failed");
    }

    public void invalidateNodes() {
        cacheExpiresAt = 0L;
        cachedNodes = List.of();
    }

    public NodeTelemetry telemetry(long nodeId, int baseWeight) {
        NodeRuntimeState state = states.get(nodeId);
        if (state == null) {
            return new NodeTelemetry(1.0, Math.max(1, baseWeight), 0L, 0L, 0.0, false, 0L);
        }
        long now = System.currentTimeMillis();
        double rate = state.successRate();
        int effWeight = effectiveWeight(baseWeight, rate);
        long cooldownUntil = state.cooldownUntil.get();
        return new NodeTelemetry(
                Math.round(rate * 1000.0) / 1000.0,
                effWeight,
                state.totalRequests.get(),
                state.failedRequests.get(),
                Math.round(state.ewmaLatencyMs * 100.0) / 100.0,
                cooldownUntil > now,
                cooldownUntil > now ? cooldownUntil : 0L
        );
    }

    RendererTarget selectNext(List<RendererTarget> nodes, Set<Long> excluded, long nowMs) {
        synchronized (selectionLock) {
            List<RendererTarget> candidates = new ArrayList<>(nodes.size());
            List<RendererTarget> cooledCandidates = new ArrayList<>(nodes.size());
            for (RendererTarget node : nodes) {
                if (excluded.contains(node.id())) {
                    continue;
                }
                NodeRuntimeState state = states.computeIfAbsent(node.id(), k -> new NodeRuntimeState());
                if (state.cooldownUntil.get() <= nowMs) {
                    candidates.add(node);
                } else {
                    cooledCandidates.add(node);
                }
            }
            if (candidates.isEmpty()) {
                if (cooledCandidates.isEmpty()) {
                    return null;
                }
                RendererTarget earliest = cooledCandidates.getFirst();
                long earliestAt = states.get(earliest.id()).cooldownUntil.get();
                for (int i = 1; i < cooledCandidates.size(); i++) {
                    RendererTarget candidate = cooledCandidates.get(i);
                    long at = states.get(candidate.id()).cooldownUntil.get();
                    if (at < earliestAt) {
                        earliest = candidate;
                        earliestAt = at;
                    }
                }
                return earliest;
            }
            if (candidates.size() == 1) {
                return candidates.getFirst();
            }

            int totalWeight = 0;
            RendererTarget best = null;
            NodeRuntimeState bestState = null;
            int bestCurrent = Integer.MIN_VALUE;

            for (RendererTarget node : candidates) {
                NodeRuntimeState state = states.computeIfAbsent(node.id(), k -> new NodeRuntimeState());
                int eff = effectiveWeight(node.baseWeight(), state.successRate());
                state.currentWeight += eff;
                totalWeight += eff;
                if (state.currentWeight > bestCurrent) {
                    bestCurrent = state.currentWeight;
                    best = node;
                    bestState = state;
                }
            }
            if (bestState != null) {
                bestState.currentWeight -= totalWeight;
            }
            return best;
        }
    }

    void recordSuccess(long nodeId, long latencyMs) {
        NodeRuntimeState state = states.computeIfAbsent(nodeId, k -> new NodeRuntimeState());
        state.recordOutcome(true);
        state.consecutiveFailures.set(0);
        state.cooldownUntil.set(0L);
        state.totalRequests.incrementAndGet();
        synchronized (state) {
            state.ewmaLatencyMs = state.ewmaLatencyMs <= 0.0
                    ? latencyMs
                    : state.ewmaLatencyMs * 0.8 + latencyMs * 0.2;
        }
    }

    void recordFailure(long nodeId, long nowMs) {
        NodeRuntimeState state = states.computeIfAbsent(nodeId, k -> new NodeRuntimeState());
        state.recordOutcome(false);
        state.totalRequests.incrementAndGet();
        state.failedRequests.incrementAndGet();
        int streak = state.consecutiveFailures.incrementAndGet();
        if (streak >= COOLDOWN_FAILURE_THRESHOLD) {
            int exponent = Math.min(streak - COOLDOWN_FAILURE_THRESHOLD, 2);
            long cooldownMs = Math.min(MAX_COOLDOWN_MS, BASE_COOLDOWN_MS << exponent);
            state.cooldownUntil.set(nowMs + cooldownMs);
        }
    }

    public static int effectiveWeight(int baseWeight, double successRate) {
        int safeBase = Math.max(1, baseWeight);
        double clampedRate = Math.max(0.05, Math.min(1.0, successRate));
        return Math.max(1, (int) Math.round(safeBase * clampedRate * clampedRate));
    }

    private List<RendererTarget> loadEnabledNodes() {
        long now = System.currentTimeMillis();
        if (now < cacheExpiresAt) {
            return cachedNodes;
        }
        List<ExternalRendererNodeEntity> entities = nodeMapper.selectList(
                new QueryWrapper<ExternalRendererNodeEntity>()
                        .eq("enabled", true)
                        .orderByAsc("id"));
        List<RendererTarget> targets = entities.stream()
                .filter(e -> e.getBaseUrl() != null && !e.getBaseUrl().isBlank()
                        && e.getSecretKey() != null && !e.getSecretKey().isBlank())
                .map(e -> new RendererTarget(
                        e.getId(),
                        e.getName(),
                        e.getBaseUrl(),
                        e.getPublicBaseUrl() == null ? "" : e.getPublicBaseUrl(),
                        ExternalRendererDeliveryMode.fromStringOrDefault(
                                e.getDeliveryMode(), ExternalRendererDeliveryMode.PROXY),
                        e.getSecretKey(),
                        e.getBaseWeight() == null ? 100 : e.getBaseWeight(),
                        e.getTimeoutMs() == null ? 8000 : e.getTimeoutMs()
                ))
                .toList();
        cachedNodes = targets;
        cacheExpiresAt = now + NODE_CACHE_TTL_MS;
        return targets;
    }

    public record NodeTelemetry(
            double successRate,
            int effectiveWeight,
            long totalRequests,
            long failedRequests,
            double ewmaLatencyMs,
            boolean inCooldown,
            long cooldownUntilEpochMs
    ) {
    }

    private static final class NodeRuntimeState {
        private final boolean[] ring = new boolean[WINDOW_SIZE];
        private int ringIndex = 0;
        private int ringCount = 0;
        private int ringSuccesses = 0;
        private int currentWeight = 0;
        private double ewmaLatencyMs = 0.0;
        private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
        private final AtomicLong cooldownUntil = new AtomicLong(0L);
        private final AtomicLong totalRequests = new AtomicLong(0L);
        private final AtomicLong failedRequests = new AtomicLong(0L);

        synchronized void recordOutcome(boolean success) {
            if (ringCount < WINDOW_SIZE) {
                ring[ringIndex] = success;
                if (success) ringSuccesses++;
                ringCount++;
            } else {
                boolean evicted = ring[ringIndex];
                if (evicted) ringSuccesses--;
                ring[ringIndex] = success;
                if (success) ringSuccesses++;
            }
            ringIndex = (ringIndex + 1) % WINDOW_SIZE;
        }

        synchronized double successRate() {
            return (ringSuccesses + LAPLACE_PRIOR) / (ringCount + LAPLACE_PRIOR);
        }
    }
}
