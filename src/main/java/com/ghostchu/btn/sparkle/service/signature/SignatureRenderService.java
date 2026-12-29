package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.SignatureTemplateEntity;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserSignatureCardEntity;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient.RenderPayload;
import com.ghostchu.btn.sparkle.service.signature.SignatureRenderClient.RendererClientException;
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
    private static final Map<String, String> DEFAULT_LABELS = buildDefaultLabels();

    private final RedisTemplate<String, String> redis;
    private final SignatureSettingsService settingsService;
    private final SignatureVariableRegistry registry;
    private final SignatureSlotValidator slotValidator;
    private final SignatureVariableResolver resolver;
    private final SignatureRendererLoadBalancer loadBalancer;
    private final SignatureStatsService statsService;
    private final IUserService userService;
    private final UserPrivacyService privacyService;

    private final ConcurrentHashMap<String, CompletableFuture<byte[]>> inFlightRenders = new ConcurrentHashMap<>();

    public SignatureRenderService(
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redis,
            SignatureSettingsService settingsService,
            SignatureVariableRegistry registry,
            SignatureSlotValidator slotValidator,
            SignatureVariableResolver resolver,
            SignatureRendererLoadBalancer loadBalancer,
            SignatureStatsService statsService,
            IUserService userService,
            UserPrivacyService privacyService
    ) {
        this.redis = redis;
        this.settingsService = settingsService;
        this.registry = registry;
        this.slotValidator = slotValidator;
        this.resolver = resolver;
        this.loadBalancer = loadBalancer;
        this.statsService = statsService;
        this.userService = userService;
        this.privacyService = privacyService;
    }

    public RenderOutcome renderPublicCard(
            UserSignatureCardEntity card,
            SignatureTemplateEntity template,
            List<UserSignatureCardEntity> allOwnerCards,
            @Nullable HttpServletRequest request
    ) {
        User owner = userService.getById(card.getUserId());
        if (owner == null || !Boolean.TRUE.equals(card.getEnabled()) || !Boolean.TRUE.equals(template.getEnabled())) {
            return RenderOutcome.transparentNoStore();
        }
        UserPrivacySettings privacy = privacyService.get(owner.getId());
        Map<String, String> bindings = slotValidator.parseBindings(card.getSlotBindings());
        boolean visitorDependent = registry.usesVisitorVariables(bindings.values());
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
            cacheKey = RedisKeyConstant.SIGNATURE_VISITOR_IMAGE_CACHE_PREFIX.getKey()
                    + card.getId() + ":" + card.getConfigVersion() + ":" + template.getVersion()
                    + ":" + privacyHash + ":" + visitorHash;
        } else {
            cacheKey = RedisKeyConstant.SIGNATURE_IMAGE_CACHE_PREFIX.getKey()
                    + card.getId() + ":" + card.getConfigVersion() + ":" + template.getVersion()
                    + ":" + privacyHash;
        }

        byte[] cached = readCachedBytes(cacheKey);
        if (cached != null) {
            return new RenderOutcome(cached, "image/png", visitorDependent, imageTtl,
                    SignatureVariableResolver.sha256Short(Base64.getEncoder().encodeToString(cached)), false);
        }

        // Single-flight request coalescing to prevent cache stampede under high concurrency.
        CompletableFuture<byte[]> created = new CompletableFuture<>();
        CompletableFuture<byte[]> existing = inFlightRenders.putIfAbsent(cacheKey, created);
        if (existing != null) {
            try {
                byte[] bytes = existing.get();
                return new RenderOutcome(bytes, "image/png", visitorDependent, imageTtl,
                        SignatureVariableResolver.sha256Short(Base64.getEncoder().encodeToString(bytes)), false);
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
            RenderPayload payload = buildRenderPayload(template, card, resolved);
            byte[] rendered = loadBalancer.renderWithFailover(payload);
            writeCachedBytes(cacheKey, rendered, Duration.ofSeconds(imageTtl));
            created.complete(rendered);
            return new RenderOutcome(rendered, "image/png", visitorDependent, imageTtl,
                    SignatureVariableResolver.sha256Short(Base64.getEncoder().encodeToString(rendered)), false);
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
        RenderPayload payload = buildRenderPayload(template, null, resolved);
        return loadBalancer.renderWithFailover(payload);
    }

    public byte[] renderTemplateSamplePreview(SignatureTemplateEntity template) throws RendererClientException {
        List<SignatureSlotSchema> slots = slotValidator.parseSlotsSchema(template.getSlotsSchema());
        Map<String, ResolvedSlotValue> resolved = resolver.resolveSampleSlots(slots);
        RenderPayload payload = buildRenderPayload(template, null, resolved);
        return loadBalancer.renderWithFailover(payload);
    }

    public long clearAllImageCache() {
        long deleted = 0L;
        deleted += deleteByPattern(RedisKeyConstant.SIGNATURE_IMAGE_CACHE_PREFIX.getKey() + "*");
        deleted += deleteByPattern(RedisKeyConstant.SIGNATURE_VISITOR_IMAGE_CACHE_PREFIX.getKey() + "*");
        deleted += deleteByPattern(RedisKeyConstant.SIGNATURE_DATA_CACHE_PREFIX.getKey() + "*");
        return deleted;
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

    private RenderPayload buildRenderPayload(
            SignatureTemplateEntity template,
            @Nullable UserSignatureCardEntity card,
            Map<String, ResolvedSlotValue> resolvedSlots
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
        String format = template.getOutputFormat() == null ? "png" : template.getOutputFormat();
        return new RenderPayload(
                template.getHtmlTemplate(),
                template.getCssContent() == null ? "" : template.getCssContent(),
                template.getJsContent() == null ? "" : template.getJsContent(),
                template.getWidth(),
                template.getHeight(),
                scale,
                format,
                data
        );
    }

    private byte @Nullable [] readCachedBytes(String key) {
        try {
            String encoded = redis.opsForValue().get(key);
            if (encoded == null || encoded.isBlank()) return null;
            return Base64.getDecoder().decode(encoded);
        } catch (Exception ex) {
            return null;
        }
    }

    private void writeCachedBytes(String key, byte[] bytes, Duration ttl) {
        try {
            redis.opsForValue().set(key, Base64.getEncoder().encodeToString(bytes), ttl);
        } catch (Exception ex) {
            log.debug("Failed to cache signature image key {}: {}", key, ex.getMessage());
        }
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
            byte[] imageBytes,
            String contentType,
            boolean visitorDependent,
            int maxAgeSeconds,
            String etag,
            boolean fallback
    ) {
        public static RenderOutcome transparentNoStore() {
            return new RenderOutcome(TRANSPARENT_PIXEL_PNG, "image/png", true, 0, "\"transparent\"", true);
        }
    }
}
