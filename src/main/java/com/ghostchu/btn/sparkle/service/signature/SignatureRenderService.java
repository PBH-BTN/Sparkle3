package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRenderRequest;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRenderResult;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererClient.RendererClientException;
import com.ghostchu.btn.sparkle.service.renderer.ExternalRendererService;
import com.ghostchu.btn.sparkle.service.renderer.RenderCacheDirective;
import com.ghostchu.btn.sparkle.service.signature.SignatureDiskCache.CachedFile;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableResolver.CardStatsSnapshot;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableResolver.ResolvedSlotValue;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableResolver.VisitorContext;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;

@Slf4j
@Service
public class SignatureRenderService {
    // 1x1 transparent PNG (67 bytes).
    public static final byte[] TRANSPARENT_PIXEL_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");
    private static final int MAX_VISITOR_IMAGE_TTL_SECONDS = 300;
    private static final double SOFT_REFRESH_RATIO = 0.20;
    private static final Map<String, String> DEFAULT_LABELS = buildDefaultLabels();

    private final RedisTemplate<String, String> redis;
    private final SignatureDiskCache diskCache;
    private final SignatureSettingsService settingsService;
    private final SignatureVariableRegistry registry;
    private final SignatureSlotValidator slotValidator;
    private final SignatureVariableResolver resolver;
    private final ExternalRendererService externalRenderer;
    private final SignatureStatsService statsService;
    private final SignatureRefreshMqService refreshMqService;
    private final IUserService userService;
    private final UserPrivacyService privacyService;

    private final ConcurrentHashMap<String, CompletableFuture<RenderOutcome>> inFlightRenders = new ConcurrentHashMap<>();

    public SignatureRenderService(
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
            SignatureDiskCache diskCache,
            SignatureSettingsService settingsService,
            SignatureVariableRegistry registry,
            SignatureSlotValidator slotValidator,
            SignatureVariableResolver resolver,
            ExternalRendererService externalRenderer,
            SignatureStatsService statsService,
            SignatureRefreshMqService refreshMqService,
            IUserService userService,
            UserPrivacyService privacyService
    ) {
        this.redis = redis;
        this.diskCache = diskCache;
        this.settingsService = settingsService;
        this.registry = registry;
        this.slotValidator = slotValidator;
        this.resolver = resolver;
        this.externalRenderer = externalRenderer;
        this.statsService = statsService;
        this.refreshMqService = refreshMqService;
        this.userService = userService;
        this.privacyService = privacyService;
    }

    public RenderOutcome renderPublicCard(
            UserSignatureCardEntity card,
            SignatureTemplateEntity template,
            List<UserSignatureCardEntity> allOwnerCards,
            @Nullable HttpServletRequest request
    ) {
        return resolveAndRender(card, template, allOwnerCards, request, true);
    }

    public void warmCardCache(
            UserSignatureCardEntity card,
            SignatureTemplateEntity template,
            List<UserSignatureCardEntity> allOwnerCards
    ) {
        Map<String, String> bindings = slotValidator.parseBindings(card.getSlotBindings());
        if (registry.usesVisitorVariables(bindings.values())) {
            return;
        }
        resolveAndRender(card, template, allOwnerCards, null, false);
    }

    private RenderOutcome resolveAndRender(
            UserSignatureCardEntity card,
            SignatureTemplateEntity template,
            List<UserSignatureCardEntity> allOwnerCards,
            @Nullable HttpServletRequest request,
            boolean allowCachedHit
    ) {
        User owner = userService.getById(card.getUserId());
        if (owner == null || !Boolean.TRUE.equals(card.getEnabled()) || !Boolean.TRUE.equals(template.getEnabled())) {
            return RenderOutcome.transparentNoStore();
        }
        UserPrivacySettings privacy = privacyService.get(owner.getId());
        Map<String, String> bindings = slotValidator.parseBindings(card.getSlotBindings());
        boolean visitorDependent = registry.usesVisitorVariables(bindings.values());
        RenderCacheDirective cacheDirective = registry.resolveCacheDirective(bindings.values());
        SignatureSettingsService.SignatureSettings settings = settingsService.get();
        int baseTtl = settings.cacheTtlSeconds();
        int imageTtl = visitorDependent ? Math.min(baseTtl, MAX_VISITOR_IMAGE_TTL_SECONDS) : baseTtl;

        String privacyHash = resolver.privacyFingerprint(owner, privacy);
        String cacheKey;
        if (visitorDependent) {
            VisitorContext visitor = request == null
                    ? new VisitorContext("--", "--", "--", "--", "--", "--", "--", "--", "--", "DIRECT")
                    : resolver.extractVisitor(request);
            String visitorHash = SignatureVariableResolver.sha256Short(visitor.ip() + "|" + visitor.userAgent());
            cacheKey = "sig:v:" + card.getId() + ":" + card.getConfigVersion() + ":" + template.getVersion()
                    + ":" + privacyHash + ":" + visitorHash;
        } else {
            cacheKey = "sig:c:" + card.getId() + ":" + card.getConfigVersion() + ":" + template.getVersion()
                    + ":" + privacyHash;
        }

        if (allowCachedHit) {
            RenderOutcome redirectHit = readCachedRedirect(cacheKey, visitorDependent, cacheDirective);
            if (redirectHit != null) {
                if (!visitorDependent && redirectHit.needsSoftRefresh()) {
                    refreshMqService.enqueueCardRefresh(card.getId());
                }
                return redirectHit;
            }
            CachedFile diskHit = diskCache.get(cacheKey);
            if (diskHit != null) {
                if (!visitorDependent && diskHit.needsSoftRefresh()) {
                    refreshMqService.enqueueCardRefresh(card.getId());
                }
                return new RenderOutcome(diskHit.bytes(), null, diskHit.contentType(),
                        visitorDependent, cacheDirective, diskHit.remainingSeconds(), diskHit.etag(), false, false);
            }
        }

        // Single-flight request coalescing to prevent cache stampede under high concurrency.
        CompletableFuture<RenderOutcome> created = new CompletableFuture<>();
        CompletableFuture<RenderOutcome> existing = inFlightRenders.putIfAbsent(cacheKey, created);
        if (existing != null) {
            try {
                return existing.get();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return RenderOutcome.transparentNoStore();
            } catch (ExecutionException ex) {
                return RenderOutcome.transparentNoStore();
            }
        }

        try {
            CardStatsSnapshot stats = statsService.getCardStats(card, allOwnerCards);
            Map<String, ResolvedSlotValue> resolved = resolver.resolveSlots(
                    owner, privacy, bindings, stats, request, false);
            ExternalRenderRequest renderReq = buildRenderRequest(template, card, resolved, cacheKey, imageTtl, true, cacheDirective);
            ExternalRenderResult result = externalRenderer.render(renderReq);

            RenderOutcome outcome;
            if (result.isRedirect() && result.redirectUrl() != null) {
                int remaining = remainingSeconds(result.expiresAtEpochMs(), imageTtl);
                writeCachedRedirect(cacheKey, result.redirectUrl(), result.contentType(), result.etag(),
                        result.expiresAtEpochMs(), remaining);
                outcome = new RenderOutcome(null, result.redirectUrl(), result.contentType(),
                        visitorDependent, cacheDirective, remaining, result.etag(), false, false);
            } else {
                byte[] bytes = result.imageBytes() == null ? TRANSPARENT_PIXEL_PNG : result.imageBytes();
                diskCache.put(cacheKey, bytes, result.contentType(), result.etag(), imageTtl);
                outcome = new RenderOutcome(bytes, null, result.contentType(),
                        visitorDependent, cacheDirective, imageTtl, result.etag(), false, false);
            }
            created.complete(outcome);
            return outcome;
        } catch (RendererClientException ex) {
            log.warn("Unable to render signature card id={}: {}", card.getId(), ex.getMessage());
            created.completeExceptionally(ex);
            return RenderOutcome.transparentNoStore();
        } catch (Exception ex) {
            log.warn("Unexpected error rendering signature card id={}: {}", card.getId(), ex.getMessage());
            created.completeExceptionally(ex);
            return RenderOutcome.transparentNoStore();
        } finally {
            inFlightRenders.remove(cacheKey, created);
        }
    }

    public byte[] renderDraftPreview(
            User owner,
            UserPrivacySettings privacy,
            SignatureTemplateEntity template,
            Map<String, String> validatedBindings,
            CardStatsSnapshot stats,
            @Nullable HttpServletRequest request
    ) throws RendererClientException {
        Map<String, ResolvedSlotValue> resolved = resolver.resolveSlots(
                owner, privacy, validatedBindings, stats, request, true);
        ExternalRenderRequest renderReq = buildRenderRequest(template, null, resolved, null, null, false, RenderCacheDirective.NO_CACHE);
        return externalRenderer.renderBytes(renderReq);
    }

    public byte[] renderTemplateSamplePreview(SignatureTemplateEntity template) throws RendererClientException {
        List<SignatureSlotSchema> slots = slotValidator.parseSlotsSchema(template.getSlotsSchema());
        Map<String, ResolvedSlotValue> resolved = resolver.resolveSampleSlots(slots);
        ExternalRenderRequest renderReq = buildRenderRequest(template, null, resolved, null, null, false, RenderCacheDirective.NO_CACHE);
        return externalRenderer.renderBytes(renderReq);
    }

    public long clearAllImageCache() {
        long deleted = diskCache.clearAll();
        deleted += deleteByPattern(RedisKeyConstant.SIGNATURE_REDIRECT_CACHE_PREFIX.getKey() + "*");
        deleted += deleteByPattern(RedisKeyConstant.SIGNATURE_IMAGE_CACHE_PREFIX.getKey() + "*");
        deleted += deleteByPattern(RedisKeyConstant.SIGNATURE_VISITOR_IMAGE_CACHE_PREFIX.getKey() + "*");
        deleted += deleteByPattern(RedisKeyConstant.SIGNATURE_DATA_CACHE_PREFIX.getKey() + "*");
        return deleted;
    }

    private @Nullable RenderOutcome readCachedRedirect(String cacheKey, boolean visitorDependent, RenderCacheDirective cacheDirective) {
        String key = RedisKeyConstant.SIGNATURE_REDIRECT_CACHE_PREFIX.getKey() + cacheKey;
        try {
            String raw = redis.opsForValue().get(key);
            if (raw == null || raw.isBlank()) return null;
            String[] parts = raw.split("\n", 4);
            if (parts.length < 4) return null;
            long expiresAt = Long.parseLong(parts[0]);
            long now = System.currentTimeMillis();
            if (expiresAt <= now) return null;
            int remaining = (int) Math.max(0L, (expiresAt - now) / 1000L);
            long softRefreshAt = Long.parseLong(parts[1]);
            String contentType = parts[2];
            String redirectUrl = parts[3];
            return new RenderOutcome(null, redirectUrl, contentType, visitorDependent, cacheDirective,
                    remaining, "\"redir\"", false, now >= softRefreshAt);
        } catch (Exception ex) {
            return null;
        }
    }

    private void writeCachedRedirect(
            String cacheKey,
            String redirectUrl,
            String contentType,
            String etag,
            long expiresAtMs,
            int ttlSeconds
    ) {
        if (ttlSeconds <= 0) return;
        long now = System.currentTimeMillis();
        long safeExpires = expiresAtMs > now ? expiresAtMs : now + ttlSeconds * 1000L;
        long softRefreshAt = safeExpires - Math.max(5_000L, (long) ((safeExpires - now) * SOFT_REFRESH_RATIO));
        String value = safeExpires + "\n" + softRefreshAt + "\n" + contentType + "\n" + redirectUrl;
        try {
            redis.opsForValue().set(
                    RedisKeyConstant.SIGNATURE_REDIRECT_CACHE_PREFIX.getKey() + cacheKey,
                    value,
                    Duration.ofSeconds(ttlSeconds)
            );
        } catch (Exception ex) {
            log.debug("Failed to cache signature redirect URL for {}: {}", cacheKey, ex.getMessage());
        }
    }

    private long deleteByPattern(String pattern) {
        try {
            Set<String> keys = new HashSet<>();
            ScanOptions options = ScanOptions.scanOptions().match(pattern).count(200).build();
            try (Cursor<String> cursor = redis.scan(options)) {
                while (cursor.hasNext()) {
                    keys.add(cursor.next());
                }
            }
            if (keys.isEmpty()) return 0L;
            Long count = redis.delete(keys);
            return count == null ? 0L : count;
        } catch (Exception ex) {
            log.warn("Failed to clear signature cache pattern {}: {}", pattern, ex.getMessage());
            return 0L;
        }
    }

    private ExternalRenderRequest buildRenderRequest(
            SignatureTemplateEntity template,
            @Nullable UserSignatureCardEntity card,
            Map<String, ResolvedSlotValue> resolvedSlots,
            @Nullable String cacheKey,
            @Nullable Integer ttlSeconds,
            boolean allowDirectRedirect,
            RenderCacheDirective cacheDirective
    ) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("slots", resolvedSlots);
        data.put("labels", DEFAULT_LABELS);
        data.put("meta", Map.of(
                "templateCode", template.getCode() == null ? "" : template.getCode(),
                "templateName", template.getName() == null ? "" : template.getName(),
                "cardTitle", card == null || card.getTitle() == null ? "" : card.getTitle(),
                "width", template.getWidth(),
                "height", template.getHeight()
        ));
        double scale = template.getScaleFactor() == null ? 1.0 : template.getScaleFactor().doubleValue();
        String format = template.getOutputFormat() == null || template.getOutputFormat().isBlank()
                ? "webp" : template.getOutputFormat();
        return new ExternalRenderRequest(
                template.getHtmlTemplate(),
                template.getCssContent() == null ? "" : template.getCssContent(),
                template.getJsContent() == null ? "" : template.getJsContent(),
                template.getWidth(),
                template.getHeight(),
                scale,
                format,
                cacheKey,
                ttlSeconds,
                data,
                allowDirectRedirect,
                cacheDirective
        );
    }

    private static int remainingSeconds(long expiresAtMs, int fallbackSeconds) {
        if (expiresAtMs <= 0L) return fallbackSeconds;
        long delta = (expiresAtMs - System.currentTimeMillis()) / 1000L;
        return (int) Math.max(1L, Math.min(fallbackSeconds, delta));
    }

    private static Map<String, String> buildDefaultLabels() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("user.nickname", "User");
        map.put("user.uid", "UID");
        map.put("user.scoreBytes", "Bytes");
        map.put("career.ban", "Bans");
        map.put("career.banRecent", "Bans (7d)");
        map.put("career.feature", "Features");
        map.put("career.featureRecent", "Features (7d)");
        map.put("career.swarm", "Swarms");
        map.put("career.swarmRecent", "Swarms (7d)");
        map.put("career.observation", "Observations");
        map.put("career.observationRecent", "Observations (7d)");
        map.put("career.days", "Days");
        map.put("career.seeding", "Seeding");
        map.put("career.downloading", "Downloading");
        map.put("career.sentTrafficSelfReport", "Up (Self)");
        map.put("career.receivedTrafficSelfReport", "Down (Self)");
        map.put("career.sentTrafficOtherAck", "Up (ACK)");
        map.put("career.receivedTrafficOtherAck", "Down (ACK)");
        map.put("visitor.ip", "IP");
        map.put("visitor.geo", "GeoIP");
        map.put("visitor.country", "Country");
        map.put("visitor.city", "City");
        map.put("visitor.isp", "ISP");
        map.put("visitor.asn", "ASN");
        map.put("visitor.os", "OS");
        map.put("visitor.browser", "Browser");
        map.put("visitor.userAgent", "UA");
        map.put("visitor.proxyProvider", "Proxy");
        map.put("signature.views", "Views");
        map.put("signature.clicks", "Clicks");
        map.put("signature.totalViews", "Total Views");
        map.put("signature.totalClicks", "Total Clicks");
        return Map.copyOf(map);
    }

    public record RenderOutcome(
            byte @Nullable [] imageBytes,
            @Nullable String redirectUrl,
            String contentType,
            boolean visitorDependent,
            RenderCacheDirective cacheDirective,
            int maxAgeSeconds,
            String etag,
            boolean fallback,
            boolean needsSoftRefresh
    ) {
        public static RenderOutcome transparentNoStore() {
            return new RenderOutcome(TRANSPARENT_PIXEL_PNG, null, "image/png", true,
                    RenderCacheDirective.NO_CACHE, 0, "\"transparent\"", true, false);
        }
    }
}
