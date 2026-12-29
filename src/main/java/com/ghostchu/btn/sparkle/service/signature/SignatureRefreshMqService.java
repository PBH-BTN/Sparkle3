package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.mapper.SignatureTemplateMapper;
import com.ghostchu.btn.sparkle.mapper.UserSignatureCardMapper;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.mq.SparkleMqTopics;
import com.ghostchu.btn.sparkle.plugin.api.mq.MqMessage;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * Coordinates Redis-deduplicated MQ messages for asynchronous signature card pre-warming
 * and stale-while-revalidate background refreshes.
 */
@Slf4j
@Service
public class SignatureRefreshMqService {
    private static final Duration DEDUP_LOCK_TTL = Duration.ofSeconds(30);

    private final RedisTemplate<String, String> redis;
    private final UserSignatureCardMapper cardMapper;
    private final SignatureTemplateMapper templateMapper;
    private final SignatureRenderService renderService;
    private @Nullable SparkleMqService mqService;

    public SignatureRefreshMqService(
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
            UserSignatureCardMapper cardMapper,
            SignatureTemplateMapper templateMapper,
            @Lazy SignatureRenderService renderService
    ) {
        this.redis = redis;
        this.cardMapper = cardMapper;
        this.templateMapper = templateMapper;
        this.renderService = renderService;
    }

    @Autowired(required = false)
    public void setMqService(@Nullable SparkleMqService mqService) {
        this.mqService = mqService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startConsumer() {
        if (mqService == null) {
            return;
        }
        try {
            mqService.subscribe(
                    mqService.topic(SparkleMqTopics.SIGNATURE_RENDER_REFRESH),
                    mqService.consumerGroup(SparkleMqTopics.SIGNATURE_RENDER_REFRESH),
                    "*",
                    1,
                    4,
                    this::consumeRefresh
            );
        } catch (Exception ex) {
            log.warn("Failed to register signature refresh MQ consumer: {}", ex.getMessage());
        }
    }

    public void enqueueCardRefresh(long cardId) {
        if (mqService == null) {
            return;
        }
        String lockKey = RedisKeyConstant.SIGNATURE_REFRESH_LOCK_PREFIX.getKey() + cardId;
        try {
            Boolean acquired = redis.opsForValue().setIfAbsent(lockKey, "1", DEDUP_LOCK_TTL);
            if (!Boolean.TRUE.equals(acquired)) {
                return;
            }
        } catch (Exception ex) {
            log.debug("Signature refresh dedup lock unavailable for card {}: {}", cardId, ex.getMessage());
        }
        try {
            mqService.sendJsonAsync(
                    mqService.topic(SparkleMqTopics.SIGNATURE_RENDER_REFRESH),
                    "REFRESH",
                    Long.toString(cardId),
                    new RefreshMessage(cardId)
            );
        } catch (Exception ex) {
            log.debug("Failed to publish signature refresh message for card {}: {}", cardId, ex.getMessage());
        }
    }

    private void consumeRefresh(MqMessage message) {
        String key = message.key();
        if (key == null || key.isBlank()) {
            return;
        }
        try {
            long cardId = Long.parseLong(key);
            UserSignatureCardEntity card = cardMapper.selectById(cardId);
            if (card == null || !Boolean.TRUE.equals(card.getEnabled())) {
                return;
            }
            SignatureTemplateEntity tpl = templateMapper.selectById(card.getTemplateId());
            if (tpl == null || !Boolean.TRUE.equals(tpl.getEnabled())) {
                return;
            }
            List<UserSignatureCardEntity> allOwnerCards = cardMapper.selectList(
                    new QueryWrapper<UserSignatureCardEntity>().eq("user_id", card.getUserId()));
            renderService.warmCardCache(card, tpl, allOwnerCards);
        } catch (Exception ex) {
            log.debug("Signature refresh consumer failed for key {}: {}", key, ex.getMessage());
        } finally {
            try {
                redis.delete(RedisKeyConstant.SIGNATURE_REFRESH_LOCK_PREFIX.getKey() + key);
            } catch (Exception ignored) {
            }
        }
    }

    public record RefreshMessage(long cardId) {
    }
}
