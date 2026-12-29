package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.DatabaseConfigService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SignatureSettingsService {
    public static final String KEY_MODE = "sparkle.signature.mode";
    public static final String KEY_FIXED_IMAGE_URL = "sparkle.signature.fixed-image-url";
    public static final String KEY_FIXED_CARD_TOKEN = "sparkle.signature.fixed-card-token";
    public static final String KEY_CACHE_TTL_SECONDS = "sparkle.signature.cache-ttl-seconds";
    public static final String KEY_MAX_CARDS_PER_USER = "sparkle.signature.max-cards-per-user";

    public static final int DEFAULT_CACHE_TTL_SECONDS = 3600;
    public static final int MIN_CACHE_TTL_SECONDS = 60;
    public static final int MAX_CACHE_TTL_SECONDS = 86400;

    public static final int DEFAULT_MAX_CARDS_PER_USER = 10;
    public static final int MIN_MAX_CARDS_PER_USER = 1;
    public static final int MAX_MAX_CARDS_PER_USER = 50;

    private static final List<String> ALL_KEYS = List.of(
            KEY_MODE,
            KEY_FIXED_IMAGE_URL,
            KEY_FIXED_CARD_TOKEN,
            KEY_CACHE_TTL_SECONDS,
            KEY_MAX_CARDS_PER_USER
    );

    private final DatabaseConfigService configService;

    @PostConstruct
    public void ensureDefaults() {
        configService.insertIfMissing(KEY_MODE, SignatureGlobalMode.NORMAL.name(), "sql-default");
        configService.insertIfMissing(KEY_FIXED_IMAGE_URL, "", "sql-default");
        configService.insertIfMissing(KEY_FIXED_CARD_TOKEN, "", "sql-default");
        configService.insertIfMissing(KEY_CACHE_TTL_SECONDS, Integer.toString(DEFAULT_CACHE_TTL_SECONDS), "sql-default");
        configService.insertIfMissing(KEY_MAX_CARDS_PER_USER, Integer.toString(DEFAULT_MAX_CARDS_PER_USER), "sql-default");
    }

    public SignatureSettings get() {
        Map<String, String> values = configService.getRawValues(ALL_KEYS);
        SignatureGlobalMode mode = SignatureGlobalMode.fromStringOrDefault(
                values.get(KEY_MODE), SignatureGlobalMode.NORMAL);
        String fixedImageUrl = trimToEmpty(values.get(KEY_FIXED_IMAGE_URL));
        String fixedCardToken = trimToEmpty(values.get(KEY_FIXED_CARD_TOKEN));
        int cacheTtl = parseIntBounded(values.get(KEY_CACHE_TTL_SECONDS),
                DEFAULT_CACHE_TTL_SECONDS, MIN_CACHE_TTL_SECONDS, MAX_CACHE_TTL_SECONDS);
        int maxCards = parseIntBounded(values.get(KEY_MAX_CARDS_PER_USER),
                DEFAULT_MAX_CARDS_PER_USER, MIN_MAX_CARDS_PER_USER, MAX_MAX_CARDS_PER_USER);
        return new SignatureSettings(mode, fixedImageUrl, fixedCardToken, cacheTtl, maxCards);
    }

    public SignatureSettings update(SignatureSettings next, @Nullable Long operatorId) throws BusinessException {
        if (next == null || next.mode() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Signature mode is required");
        }
        String fixedImageUrl = trimToEmpty(next.fixedImageUrl());
        String fixedCardToken = trimToEmpty(next.fixedCardToken());
        if (next.mode() == SignatureGlobalMode.FIXED_IMAGE) {
            validateHttpUrl(fixedImageUrl);
        } else if (!fixedImageUrl.isEmpty()) {
            validateHttpUrl(fixedImageUrl);
        }
        if (next.mode() == SignatureGlobalMode.FIXED_CARD && fixedCardToken.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "A fixed signature card token is required when mode is FIXED_CARD");
        }
        if (next.cacheTtlSeconds() < MIN_CACHE_TTL_SECONDS || next.cacheTtlSeconds() > MAX_CACHE_TTL_SECONDS) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Cache TTL must be between " + MIN_CACHE_TTL_SECONDS + " and " + MAX_CACHE_TTL_SECONDS + " seconds");
        }
        if (next.maxCardsPerUser() < MIN_MAX_CARDS_PER_USER || next.maxCardsPerUser() > MAX_MAX_CARDS_PER_USER) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Max cards per user must be between " + MIN_MAX_CARDS_PER_USER + " and " + MAX_MAX_CARDS_PER_USER);
        }

        ensureDefaults();
        configService.update(KEY_MODE, next.mode().name(), operatorId);
        configService.update(KEY_FIXED_IMAGE_URL, fixedImageUrl, operatorId);
        configService.update(KEY_FIXED_CARD_TOKEN, fixedCardToken, operatorId);
        configService.update(KEY_CACHE_TTL_SECONDS, Integer.toString(next.cacheTtlSeconds()), operatorId);
        configService.update(KEY_MAX_CARDS_PER_USER, Integer.toString(next.maxCardsPerUser()), operatorId);

        return new SignatureSettings(next.mode(), fixedImageUrl, fixedCardToken,
                next.cacheTtlSeconds(), next.maxCardsPerUser());
    }

    public static void validateHttpUrl(String url) throws BusinessException {
        if (url == null || url.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Fixed image URL is required");
        }
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Fixed image URL must use http or https");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Fixed image URL must include a valid host");
            }
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Fixed image URL is invalid");
        }
    }

    private static String trimToEmpty(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    private static int parseIntBounded(@Nullable String raw, int fallback, int min, int max) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            if (parsed < min) return min;
            if (parsed > max) return max;
            return parsed;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public record SignatureSettings(
            SignatureGlobalMode mode,
            String fixedImageUrl,
            String fixedCardToken,
            int cacheTtlSeconds,
            int maxCardsPerUser
    ) {
    }
}
