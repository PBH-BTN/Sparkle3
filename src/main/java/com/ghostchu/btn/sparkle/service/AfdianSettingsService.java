package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.exception.BusinessException;
import org.jetbrains.annotations.Nullable;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class AfdianSettingsService {
    public static final String API_BASE_URL_KEY = "sparkle.afdian.api-base-url";
    public static final String USER_ID_KEY = "sparkle.afdian.user-id";
    public static final String ACCESS_TOKEN_KEY = "sparkle.afdian.access-token";
    public static final String WEBHOOK_SECRET_KEY = "sparkle.afdian.webhook-secret";
    public static final String SYNC_ENABLED_KEY = "sparkle.afdian.sync-enabled";
    public static final String LICENSE_DONATION_AMOUNT_KEY =
            "sparkle.afdian.license-donation-amount";
    public static final String LICENSE_VALID_YEARS_KEY =
            "sparkle.afdian.license-valid-years";
    public static final String LICENSE_PRIVATE_KEY_KEY =
            "sparkle.afdian.license-private-key";

    private final DatabaseConfigService databaseConfigService;
    private final Environment environment;

    public AfdianSettingsService(
            DatabaseConfigService databaseConfigService,
            Environment environment
    ) {
        this.databaseConfigService = databaseConfigService;
        this.environment = environment;
    }

    public String apiBaseUrl() {
        return normalizeBaseUrl(raw(API_BASE_URL_KEY, "https://afdian.com/api/open"));
    }

    public String userId() {
        return raw(USER_ID_KEY, "").trim();
    }

    public String accessToken() {
        return raw(ACCESS_TOKEN_KEY, "").trim();
    }

    public boolean tokenConfigured() {
        return !accessToken().isBlank();
    }

    public String webhookSecret() {
        return raw(WEBHOOK_SECRET_KEY, "").trim();
    }

    public boolean webhookSecretConfigured() {
        return !webhookSecret().isBlank();
    }

    public boolean configured() {
        return !userId().isBlank() && tokenConfigured();
    }

    public boolean syncEnabled() {
        return Boolean.parseBoolean(raw(SYNC_ENABLED_KEY, "true"));
    }

    public BigDecimal donationLicenseAmount() {
        try {
            return new BigDecimal(raw(LICENSE_DONATION_AMOUNT_KEY, "50").trim());
        } catch (NumberFormatException exception) {
            return new BigDecimal("50");
        }
    }

    public int licenseValidYears() {
        try {
            return Integer.parseInt(raw(LICENSE_VALID_YEARS_KEY, "100").trim());
        } catch (NumberFormatException exception) {
            return 100;
        }
    }

    public String licensePrivateKey() {
        return raw(LICENSE_PRIVATE_KEY_KEY, "");
    }

    public boolean licensePrivateKeyConfigured() {
        return !licensePrivateKey().isBlank();
    }

    public void update(
            String userId,
            @Nullable String accessToken,
            boolean clearToken,
            @Nullable String webhookSecret,
            boolean clearWebhookSecret,
            String apiBaseUrl,
            boolean syncEnabled,
            @Nullable Long operatorId
    ) throws BusinessException {
        String normalizedUserId = userId == null ? "" : userId.trim();
        if (normalizedUserId.length() > 128) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Afdian user ID is too long");
        }
        String normalizedBaseUrl = validateApiBaseUrl(apiBaseUrl);
        String normalizedWebhookSecret = null;
        if (!clearWebhookSecret && webhookSecret != null && !webhookSecret.isBlank()) {
            normalizedWebhookSecret = validateWebhookSecret(webhookSecret);
        }
        databaseConfigService.update(USER_ID_KEY, normalizedUserId, operatorId);
        databaseConfigService.update(API_BASE_URL_KEY, normalizedBaseUrl, operatorId);
        databaseConfigService.update(
                SYNC_ENABLED_KEY,
                Boolean.toString(syncEnabled),
                operatorId
        );
        if (clearToken) {
            databaseConfigService.updateSensitive(ACCESS_TOKEN_KEY, "", operatorId);
        } else if (accessToken != null && !accessToken.isBlank()) {
            String normalizedToken = accessToken.trim();
            if (normalizedToken.length() > 4_096) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "Afdian access token is too long");
            }
            databaseConfigService.updateSensitive(
                    ACCESS_TOKEN_KEY,
                    normalizedToken,
                    operatorId
            );
        }
        if (clearWebhookSecret) {
            databaseConfigService.updateSensitive(WEBHOOK_SECRET_KEY, "", operatorId);
        } else if (normalizedWebhookSecret != null) {
            databaseConfigService.updateSensitive(
                    WEBHOOK_SECRET_KEY,
                    normalizedWebhookSecret,
                    operatorId
            );
        }
    }

    public String validateWebhookSecret(String value) throws BusinessException {
        String normalized = value == null ? "" : value.trim();
        if (normalized.length() > 512) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Afdian webhook secret is too long");
        }
        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "Afdian webhook secret cannot contain whitespace or control characters");
            }
        }
        return normalized;
    }

    /**
     * Licence rules are shared by every membership platform, not by Afdian.
     */
    public void updateLicense(
            String donationAmountRaw,
            int validYears,
            @Nullable String privateKey,
            boolean clearPrivateKey,
            @Nullable Long operatorId
    ) throws BusinessException {
        if (validYears < 1 || validYears > 1_000) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "License validity must be between 1 and 1,000 years");
        }
        updateDonationLicenseAmount(donationAmountRaw, operatorId);
        databaseConfigService.update(
                LICENSE_VALID_YEARS_KEY,
                String.valueOf(validYears),
                operatorId
        );
        if (clearPrivateKey) {
            databaseConfigService.updateSensitive(
                    LICENSE_PRIVATE_KEY_KEY,
                    "",
                    operatorId
            );
        } else if (privateKey != null && !privateKey.isBlank()) {
            if (privateKey.length() > 16_384) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "License private key is too long");
            }
            databaseConfigService.updateSensitive(
                    LICENSE_PRIVATE_KEY_KEY,
                    privateKey.trim(),
                    operatorId
            );
        }
    }

    public void updateDonationLicenseAmount(String donationAmountRaw, @Nullable Long operatorId)
            throws BusinessException {
        BigDecimal donationAmount;
        try {
            donationAmount = new BigDecimal(
                    donationAmountRaw == null ? "" : donationAmountRaw.trim()
            );
        } catch (NumberFormatException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "License donation amount must be a valid number");
        }
        if (donationAmount.signum() <= 0
                || donationAmount.compareTo(new BigDecimal("1000000")) > 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "License donation amount must be between 0 and 1,000,000");
        }
        databaseConfigService.update(
                LICENSE_DONATION_AMOUNT_KEY,
                donationAmount.stripTrailingZeros().toPlainString(),
                operatorId
        );
    }

    public String validateApiBaseUrl(String value) throws BusinessException {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Afdian API base URL is required");
        }
        URI uri;
        try {
            uri = URI.create(normalized);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Afdian API base URL is invalid");
        }
        if (uri.getScheme() == null
                || !("https".equalsIgnoreCase(uri.getScheme())
                || "http".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null
                || uri.getQuery() != null
                || uri.getFragment() != null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Afdian API base URL must be an HTTP(S) URL without query or fragment");
        }
        return normalizeBaseUrl(normalized);
    }

    private String normalizeBaseUrl(String value) {
        return value.trim().replaceAll("/+$", "");
    }

    private String raw(String key, String fallback) {
        Map<String, String> values = databaseConfigService.getRawValues(List.of(key));
        String value = values.get(key);
        if (value != null) {
            return value;
        }
        return environment.getProperty(key, fallback);
    }
}
