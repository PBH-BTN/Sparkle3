package com.ghostchu.btn.sparkle.service.points;

import com.ghostchu.btn.sparkle.constants.PointCategory;
import com.ghostchu.btn.sparkle.service.btn.BtnRuntimeConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PointAwardBatcherTest {
    private PointsService pointsService;
    private BtnRuntimeConfigService btnConfigService;
    private RedisTemplate<String, String> redis;
    private PointAwardBatcher batcher;

    @BeforeEach
    void setUp() {
        pointsService = mock(PointsService.class);
        btnConfigService = mock(BtnRuntimeConfigService.class);
        when(btnConfigService.text("points", "timeZone")).thenReturn("UTC");
        redis = mock(RedisTemplate.class);
        batcher = new PointAwardBatcher(pointsService, btnConfigService, redis);
    }

    @Test
    void skipsDbCommitCompletelyWhenClaimsAndAppActivityAlreadySetInBitmaps() {
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 22, 10, 0, 0, 0, ZoneOffset.UTC);
        PointAwardBucket bucket = new PointAwardBucket(1L, "RULES_FETCH", now);
        bucket.addClaim("ACTIVE_APP_DAILY", "2026-12-22:99", PointCategory.ACTIVE_APP, 10);
        bucket.addAppActivity(99L);

        // 1st pipeline: claimed bitmap GETBIT -> true; 2nd pipeline: touched bitmap GETBIT -> true
        when(redis.executePipelined(any(RedisCallback.class)))
                .thenReturn(List.of(Boolean.TRUE), List.of(Boolean.TRUE));

        batcher.enqueue(bucket);
        batcher.flush();

        verifyNoInteractions(pointsService);
        verify(redis, times(2)).executePipelined(any(RedisCallback.class));
    }

    @Test
    void mergesBucketsSortsByUserIdAndSetsBitmapOnlyAfterCommit() {
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 22, 10, 0, 0, 0, ZoneOffset.UTC);
        PointAwardBucket u20a = new PointAwardBucket(20L, "BAN_HISTORY_SYNC", now);
        u20a.addContribution(PointCategory.BAN_HISTORY, 5, 1, 0);
        u20a.addAppActivity(200L);

        PointAwardBucket u20b = new PointAwardBucket(20L, "BAN_HISTORY_SYNC", now);
        u20b.addContribution(PointCategory.BAN_HISTORY, 7, 2, 0);
        u20b.addClaim("ACTIVE_APP_DAILY", "2026-12-22:200", PointCategory.ACTIVE_APP, 10);

        PointAwardBucket u5 = new PointAwardBucket(5L, "SWARM_SYNC", now);
        u5.addContribution(PointCategory.SWARM_TRACKER, 3, 1, 0);

        // 1st: claimed GETBIT -> false, 2nd: touched GETBIT -> false, 3rd: post-commit SETBIT
        when(redis.executePipelined(any(RedisCallback.class)))
                .thenReturn(List.of(Boolean.FALSE), List.of(Boolean.FALSE), List.of());

        batcher.enqueue(u20a);
        batcher.enqueue(u20b);
        batcher.enqueue(u5);
        batcher.flush();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PointAwardBucket>> captor = ArgumentCaptor.forClass(List.class);
        verify(pointsService).commitAll(captor.capture());
        List<PointAwardBucket> committed = captor.getValue();
        assertEquals(2, committed.size());
        assertEquals(5L, committed.get(0).getUserId());
        assertEquals(20L, committed.get(1).getUserId());
        assertEquals(12L, committed.get(1).getContributions().get(PointCategory.BAN_HISTORY).getPoints());
        assertTrue(committed.get(1).getAppActivities().containsKey(200L));
        verify(redis, times(3)).executePipelined(any(RedisCallback.class));
    }

    @Test
    void doesNotSetRedisBitsWhenDbCommitFails() {
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 22, 10, 0, 0, 0, ZoneOffset.UTC);
        PointAwardBucket bucket = new PointAwardBucket(1L, "RULES_FETCH", now);
        bucket.addClaim("ACTIVE_APP_DAILY", "2026-12-22:99", PointCategory.ACTIVE_APP, 10);
        bucket.addAppActivity(99L);

        when(redis.executePipelined(any(RedisCallback.class)))
                .thenReturn(List.of(Boolean.FALSE), List.of(Boolean.FALSE));
        doThrow(new RuntimeException("db failure")).when(pointsService).commitAll(anyList());

        batcher.enqueue(bucket);
        batcher.flush();

        // Only the 2 read pipelines ran; no 3rd post-commit write pipeline
        verify(redis, times(2)).executePipelined(any(RedisCallback.class));
    }
}
