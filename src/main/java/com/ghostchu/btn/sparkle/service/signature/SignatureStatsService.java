package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.mapper.UserSignatureCardMapper;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableResolver.CardStatsSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class SignatureStatsService {
    private final RedisTemplate<String, String> redis;
    private final UserSignatureCardMapper cardMapper;

    public SignatureStatsService(
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
            UserSignatureCardMapper cardMapper
    ) {
        this.redis = redis;
        this.cardMapper = cardMapper;
    }

    public void recordView(long cardId) {
        try {
            redis.opsForHash().increment(RedisKeyConstant.SIGNATURE_VIEWS_DELTA.getKey(),
                    Long.toString(cardId), 1L);
        } catch (Exception ex) {
            log.debug("Failed to record signature view delta for card {}: {}", cardId, ex.getMessage());
        }
    }

    public void recordClick(long cardId) {
        try {
            redis.opsForHash().increment(RedisKeyConstant.SIGNATURE_CLICKS_DELTA.getKey(),
                    Long.toString(cardId), 1L);
        } catch (Exception ex) {
            log.debug("Failed to record signature click delta for card {}: {}", cardId, ex.getMessage());
        }
    }

    public CardStatsSnapshot getCardStats(UserSignatureCardEntity card, List<UserSignatureCardEntity> allUserCards) {
        Map<Long, Long> viewDeltas = readDeltas(RedisKeyConstant.SIGNATURE_VIEWS_DELTA.getKey());
        Map<Long, Long> clickDeltas = readDeltas(RedisKeyConstant.SIGNATURE_CLICKS_DELTA.getKey());

        long cardViews = safeLong(card.getViewCount()) + viewDeltas.getOrDefault(card.getId(), 0L);
        long cardClicks = safeLong(card.getClickCount()) + clickDeltas.getOrDefault(card.getId(), 0L);

        long totalViews = 0L;
        long totalClicks = 0L;
        for (UserSignatureCardEntity item : allUserCards) {
            totalViews += safeLong(item.getViewCount()) + viewDeltas.getOrDefault(item.getId(), 0L);
            totalClicks += safeLong(item.getClickCount()) + clickDeltas.getOrDefault(item.getId(), 0L);
        }
        return new CardStatsSnapshot(cardViews, cardClicks, totalViews, totalClicks);
    }

    public Map<Long, Long> pendingViewDeltas() {
        return readDeltas(RedisKeyConstant.SIGNATURE_VIEWS_DELTA.getKey());
    }

    public Map<Long, Long> pendingClickDeltas() {
        return readDeltas(RedisKeyConstant.SIGNATURE_CLICKS_DELTA.getKey());
    }

    public long[] getUserTotalStats(List<UserSignatureCardEntity> userCards) {
        Map<Long, Long> viewDeltas = readDeltas(RedisKeyConstant.SIGNATURE_VIEWS_DELTA.getKey());
        Map<Long, Long> clickDeltas = readDeltas(RedisKeyConstant.SIGNATURE_CLICKS_DELTA.getKey());
        long views = 0L;
        long clicks = 0L;
        for (UserSignatureCardEntity item : userCards) {
            views += safeLong(item.getViewCount()) + viewDeltas.getOrDefault(item.getId(), 0L);
            clicks += safeLong(item.getClickCount()) + clickDeltas.getOrDefault(item.getId(), 0L);
        }
        return new long[]{views, clicks};
    }

    public int flushPendingDeltas() {
        Map<Long, Long> views = drainHash(RedisKeyConstant.SIGNATURE_VIEWS_DELTA.getKey());
        Map<Long, Long> clicks = drainHash(RedisKeyConstant.SIGNATURE_CLICKS_DELTA.getKey());
        Set<Long> cardIds = new HashSet<>();
        cardIds.addAll(views.keySet());
        cardIds.addAll(clicks.keySet());
        if (cardIds.isEmpty()) {
            return 0;
        }
        int updated = 0;
        for (Long cardId : cardIds) {
            long v = views.getOrDefault(cardId, 0L);
            long c = clicks.getOrDefault(cardId, 0L);
            if (v == 0L && c == 0L) {
                continue;
            }
            try {
                updated += cardMapper.incrementStats(cardId, v, c);
            } catch (Exception ex) {
                // Re-queue failed increments so counters are not lost.
                if (v > 0) redis.opsForHash().increment(RedisKeyConstant.SIGNATURE_VIEWS_DELTA.getKey(), Long.toString(cardId), v);
                if (c > 0) redis.opsForHash().increment(RedisKeyConstant.SIGNATURE_CLICKS_DELTA.getKey(), Long.toString(cardId), c);
                log.warn("Failed to flush stats for signature card {}: {}", cardId, ex.getMessage());
            }
        }
        return updated;
    }

    private Map<Long, Long> readDeltas(String key) {
        try {
            HashOperations<String, Object, Object> ops = redis.opsForHash();
            Map<Object, Object> raw = ops.entries(key);
            if (raw.isEmpty()) return Map.of();
            Map<Long, Long> parsed = new HashMap<>(raw.size());
            for (Map.Entry<Object, Object> entry : raw.entrySet()) {
                try {
                    long id = Long.parseLong(String.valueOf(entry.getKey()));
                    long val = Long.parseLong(String.valueOf(entry.getValue()));
                    if (val > 0) parsed.put(id, val);
                } catch (NumberFormatException ignored) {
                }
            }
            return parsed;
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private Map<Long, Long> drainHash(String key) {
        Map<Long, Long> snapshot = readDeltas(key);
        if (snapshot.isEmpty()) {
            return Map.of();
        }
        HashOperations<String, Object, Object> ops = redis.opsForHash();
        Map<Long, Long> drained = new HashMap<>(snapshot.size());
        for (Map.Entry<Long, Long> entry : snapshot.entrySet()) {
            String field = Long.toString(entry.getKey());
            long amount = entry.getValue();
            if (amount <= 0) continue;
            // Subtract atomically instead of deleting so concurrent increments survive.
            Long remaining = ops.increment(key, field, -amount);
            if (remaining != null && remaining <= 0L) {
                ops.delete(key, field);
            }
            drained.put(entry.getKey(), amount);
        }
        return drained;
    }

    private static long safeLong(Long value) {
        return value == null ? 0L : value;
    }
}
