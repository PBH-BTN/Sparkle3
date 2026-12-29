package com.ghostchu.btn.sparkle.service.signature;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRenderResult;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererDeliveryMode;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererService;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableResolver.CardStatsSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SignatureRenderServiceTest {
    @TempDir
    Path tempDir;

    @SuppressWarnings("unchecked")
    @Test
    void coalescesConcurrentRendersAndCachesWebpOnDisk() throws Exception {
        RedisTemplate<String, String> redis = mock(RedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.get(anyString())).thenReturn(null);

        SignatureDiskCache diskCache = new SignatureDiskCache(tempDir.toString());
        SignatureSettingsService settings = mock(SignatureSettingsService.class);
        when(settings.get()).thenReturn(new SignatureSettingsService.SignatureSettings(
                SignatureGlobalMode.NORMAL, "", "", 3600, 10));

        SignatureVariableRegistry registry = new SignatureVariableRegistry();
        SignatureSlotValidator validator = new SignatureSlotValidator(registry, new ObjectMapper());
        SignatureVariableResolver resolver = mock(SignatureVariableResolver.class);
        ExternalRendererService externalRenderer = mock(ExternalRendererService.class);
        SignatureStatsService stats = mock(SignatureStatsService.class);
        SignatureRefreshMqService refreshMq = mock(SignatureRefreshMqService.class);
        IUserService users = mock(IUserService.class);
        UserPrivacyService privacy = mock(UserPrivacyService.class);

        when(users.getById(10L)).thenReturn(new User().setId(10L).setNickname("User10"));
        when(privacy.get(10L)).thenReturn(UserPrivacySettings.defaults(10L));
        when(resolver.privacyFingerprint(any(), any())).thenReturn("abc123");
        when(stats.getCardStats(any(), any())).thenReturn(CardStatsSnapshot.ZERO);
        when(resolver.resolveSlots(any(), any(), any(), any(), any(), anyBoolean())).thenReturn(Map.of());

        AtomicInteger renderCalls = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(1);
        byte[] renderedWebp = new byte[]{82, 73, 70, 70, 9, 8, 7, 6};
        when(externalRenderer.render(any())).thenAnswer(inv -> {
            renderCalls.incrementAndGet();
            entered.countDown();
            Thread.sleep(150);
            return new ExternalRenderResult(
                    ExternalRendererDeliveryMode.PROXY, renderedWebp, null, "image/webp", "\"w1\"", 0L, 1L);
        });

        SignatureRenderService service = new SignatureRenderService(
                redis, diskCache, settings, registry, validator, resolver,
                externalRenderer, stats, refreshMq, users, privacy);

        UserSignatureCardEntity card = new UserSignatureCardEntity()
                .setId(5L).setUserId(10L).setTemplateId(1L).setEnabled(true)
                .setConfigVersion(1).setSlotBindings("{\"title\":\"user.nickname\"}");
        SignatureTemplateEntity tpl = new SignatureTemplateEntity()
                .setId(1L).setCode("classic").setName("Classic").setEnabled(true)
                .setVersion(1).setWidth(640).setHeight(180).setScaleFactor(BigDecimal.ONE)
                .setOutputFormat("webp").setHtmlTemplate("<div/>");

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<SignatureRenderService.RenderOutcome> f1 =
                    pool.submit(() -> service.renderPublicCard(card, tpl, List.of(card), null));
            entered.await();
            Future<SignatureRenderService.RenderOutcome> f2 =
                    pool.submit(() -> service.renderPublicCard(card, tpl, List.of(card), null));
            Future<SignatureRenderService.RenderOutcome> f3 =
                    pool.submit(() -> service.renderPublicCard(card, tpl, List.of(card), null));

            var r1 = f1.get();
            var r2 = f2.get();
            var r3 = f3.get();
            assertEquals(1, renderCalls.get());
            assertArrayEquals(renderedWebp, r1.imageBytes());
            assertArrayEquals(renderedWebp, r2.imageBytes());
            assertArrayEquals(renderedWebp, r3.imageBytes());
            assertEquals("image/webp", r1.contentType());
            assertFalse(r1.visitorDependent());
            assertEquals(3600, r1.maxAgeSeconds());
        }

        // Subsequent request hits local disk cache without calling renderer again.
        var cached = service.renderPublicCard(card, tpl, List.of(card), null);
        assertEquals(1, renderCalls.get());
        assertArrayEquals(renderedWebp, cached.imageBytes());
    }
}
