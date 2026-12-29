package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.DatabaseConfigService;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
public class AbuseIpDbSettingsService {
    public static final String API_KEY = "sparkle.ip-query.abuseipdb.api-key";
    public static final String QUERY_ENABLED = "sparkle.ip-query.abuseipdb.query-enabled";
    public static final String MAX_AGE_IN_DAYS = "sparkle.ip-query.abuseipdb.max-age-in-days";
    public static final String CACHE_TTL_SECONDS = "sparkle.ip-query.abuseipdb.cache-ttl-seconds";
    public static final String TIMEOUT_MS = "sparkle.ip-query.abuseipdb.timeout-ms";
    public static final String REPORT_ENABLED = "sparkle.ip-query.abuseipdb.report-enabled";
    public static final String REPORT_DRY_RUN = "sparkle.ip-query.abuseipdb.report-dry-run";
    public static final String REPORT_COOLDOWN_HOURS = "sparkle.ip-query.abuseipdb.report-cooldown-hours";
    public static final String REPORT_EXCLUDE_ALLOWLIST = "sparkle.ip-query.abuseipdb.report-exclude-allowlist";
    public static final String AUTO_SINGLE_ENABLED = "sparkle.ip-query.abuseipdb.auto-single-enabled";
    public static final String AUTO_SINGLE_DAILY_CAP = "sparkle.ip-query.abuseipdb.auto-single-daily-cap";
    public static final String AUTO_BULK_ENABLED = "sparkle.ip-query.abuseipdb.auto-bulk-enabled";
    public static final String AUTO_BULK_CRON = "sparkle.ip-query.abuseipdb.auto-bulk-cron";
    public static final String QUOTA_RESERVE_THRESHOLD = "sparkle.ip-query.abuseipdb.quota-reserve-threshold";
    public static final String DEFAULT_CATEGORIES = "sparkle.ip-query.abuseipdb.default-categories";
    public static final String DEFAULT_COMMENT_TEMPLATE = "sparkle.ip-query.abuseipdb.default-comment-template";

    public static final String DEFAULT_TEMPLATE_TEXT =
            "[PeerBanHelper BTN] Malicious BitTorrent peer detected via {{sourceType}} {{ruleName}}{{tagName}} "
                    + "({{banCount}} bans across {{distinctApps}} nodes in {{banWindow}}).";

    public static final List<String> ALL_KEYS = List.of(
            API_KEY,
            QUERY_ENABLED,
            MAX_AGE_IN_DAYS,
            CACHE_TTL_SECONDS,
            TIMEOUT_MS,
            REPORT_ENABLED,
            REPORT_DRY_RUN,
            REPORT_COOLDOWN_HOURS,
            REPORT_EXCLUDE_ALLOWLIST,
            AUTO_SINGLE_ENABLED,
            AUTO_SINGLE_DAILY_CAP,
            AUTO_BULK_ENABLED,
            AUTO_BULK_CRON,
            QUOTA_RESERVE_THRESHOLD,
            DEFAULT_CATEGORIES,
            DEFAULT_COMMENT_TEMPLATE
    );

    private static final Duration CACHE_TTL = Duration.ofSeconds(5);

    private static final Settings DEFAULTS = new Settings(
            "",
            true,
            90,
            3600,
            3000,
            false,
            true,
            24,
            true,
            false,
            200,
            false,
            "0 0 */6 * * *",
            50,
            List.of(19),
            DEFAULT_TEMPLATE_TEXT
    );

    private final DatabaseConfigService databaseConfigService;
    private volatile Settings cached;
    private volatile long cacheExpiresAt;
    private volatile boolean keysEnsured;

    public AbuseIpDbSettingsService(DatabaseConfigService databaseConfigService) {
        this.databaseConfigService = databaseConfigService;
    }

    public @NotNull Settings get() {
        long now = System.currentTimeMillis();
        Settings current = cached;
        if (current != null && now < cacheExpiresAt) {
            return current;
        }
        synchronized (this) {
            current = cached;
            if (current != null && now < cacheExpiresAt) {
                return current;
            }
            ensureKeys();
            current = load();
            cached = current;
            cacheExpiresAt = now + CACHE_TTL.toMillis();
            return current;
        }
    }

    @Transactional
    public @NotNull Settings update(@NotNull UpdateRequest request, @Nullable Long operatorId)
            throws BusinessException {
        ensureKeys();
        Settings current = load();
        String apiKey = request.clearApiKey()
                ? ""
                : request.apiKey() == null || request.apiKey().isBlank()
                ? current.apiKey()
                : request.apiKey().trim();
        List<Integer> categories = AbuseIpDbCategoryCatalog.normalize(request.defaultCategories());
        Settings normalized = validate(new Settings(
                apiKey,
                request.queryEnabled(),
                request.maxAgeInDays(),
                request.cacheTtlSeconds(),
                request.timeoutMs(),
                request.reportEnabled(),
                request.reportDryRun(),
                request.reportCooldownHours(),
                request.reportExcludeAllowlist(),
                request.autoSingleEnabled(),
                request.autoSingleDailyCap(),
                request.autoBulkEnabled(),
                trim(request.autoBulkCron()),
                request.quotaReserveThreshold(),
                categories,
                request.defaultCommentTemplate() == null ? "" : request.defaultCommentTemplate().trim()
        ));

        Map<String, String> values = new LinkedHashMap<>();
        values.put(QUERY_ENABLED, Boolean.toString(normalized.queryEnabled()));
        values.put(MAX_AGE_IN_DAYS, Integer.toString(normalized.maxAgeInDays()));
        values.put(CACHE_TTL_SECONDS, Integer.toString(normalized.cacheTtlSeconds()));
        values.put(TIMEOUT_MS, Integer.toString(normalized.timeoutMs()));
        values.put(REPORT_ENABLED, Boolean.toString(normalized.reportEnabled()));
        values.put(REPORT_DRY_RUN, Boolean.toString(normalized.reportDryRun()));
        values.put(REPORT_COOLDOWN_HOURS, Integer.toString(normalized.reportCooldownHours()));
        values.put(REPORT_EXCLUDE_ALLOWLIST, Boolean.toString(normalized.reportExcludeAllowlist()));
        values.put(AUTO_SINGLE_ENABLED, Boolean.toString(normalized.autoSingleEnabled()));
        values.put(AUTO_SINGLE_DAILY_CAP, Integer.toString(normalized.autoSingleDailyCap()));
        values.put(AUTO_BULK_ENABLED, Boolean.toString(normalized.autoBulkEnabled()));
        values.put(AUTO_BULK_CRON, normalized.autoBulkCron());
        values.put(QUOTA_RESERVE_THRESHOLD, Integer.toString(normalized.quotaReserveThreshold()));
        values.put(DEFAULT_CATEGORIES, formatCategories(normalized.defaultCategories()));
        values.put(DEFAULT_COMMENT_TEMPLATE, normalized.defaultCommentTemplate());

        for (Map.Entry<String, String> entry : values.entrySet()) {
            databaseConfigService.update(entry.getKey(), entry.getValue(), operatorId);
        }
        databaseConfigService.updateSensitive(API_KEY, normalized.apiKey(), operatorId);

        cached = normalized;
        cacheExpiresAt = System.currentTimeMillis() + CACHE_TTL.toMillis();
        return normalized;
    }

    public void invalidate() {
        cached = null;
        cacheExpiresAt = 0;
    }

    private void ensureKeys() {
        if (keysEnsured) {
            return;
        }
        try {
            databaseConfigService.insertIfMissing(API_KEY, DEFAULTS.apiKey(), "yaml");
            databaseConfigService.insertIfMissing(QUERY_ENABLED, Boolean.toString(DEFAULTS.queryEnabled()), "yaml");
            databaseConfigService.insertIfMissing(MAX_AGE_IN_DAYS, Integer.toString(DEFAULTS.maxAgeInDays()), "yaml");
            databaseConfigService.insertIfMissing(CACHE_TTL_SECONDS, Integer.toString(DEFAULTS.cacheTtlSeconds()), "yaml");
            databaseConfigService.insertIfMissing(TIMEOUT_MS, Integer.toString(DEFAULTS.timeoutMs()), "yaml");
            databaseConfigService.insertIfMissing(REPORT_ENABLED, Boolean.toString(DEFAULTS.reportEnabled()), "yaml");
            databaseConfigService.insertIfMissing(REPORT_DRY_RUN, Boolean.toString(DEFAULTS.reportDryRun()), "yaml");
            databaseConfigService.insertIfMissing(REPORT_COOLDOWN_HOURS, Integer.toString(DEFAULTS.reportCooldownHours()), "yaml");
            databaseConfigService.insertIfMissing(REPORT_EXCLUDE_ALLOWLIST, Boolean.toString(DEFAULTS.reportExcludeAllowlist()), "yaml");
            databaseConfigService.insertIfMissing(AUTO_SINGLE_ENABLED, Boolean.toString(DEFAULTS.autoSingleEnabled()), "yaml");
            databaseConfigService.insertIfMissing(AUTO_SINGLE_DAILY_CAP, Integer.toString(DEFAULTS.autoSingleDailyCap()), "yaml");
            databaseConfigService.insertIfMissing(AUTO_BULK_ENABLED, Boolean.toString(DEFAULTS.autoBulkEnabled()), "yaml");
            databaseConfigService.insertIfMissing(AUTO_BULK_CRON, DEFAULTS.autoBulkCron(), "yaml");
            databaseConfigService.insertIfMissing(QUOTA_RESERVE_THRESHOLD, Integer.toString(DEFAULTS.quotaReserveThreshold()), "yaml");
            databaseConfigService.insertIfMissing(DEFAULT_CATEGORIES, formatCategories(DEFAULTS.defaultCategories()), "yaml");
            databaseConfigService.insertIfMissing(DEFAULT_COMMENT_TEMPLATE, DEFAULTS.defaultCommentTemplate(), "yaml");
            keysEnsured = true;
        } catch (Exception exception) {
            log.warn("Unable to initialize AbuseIPDB config defaults: {}", exception.getMessage());
        }
    }

    private Settings load() {
        try {
            Map<String, String> values = databaseConfigService.getRawValues(ALL_KEYS);
            List<Integer> categories = parseCategories(values.get(DEFAULT_CATEGORIES), DEFAULTS.defaultCategories());
            String cron = text(values.get(AUTO_BULK_CRON), DEFAULTS.autoBulkCron());
            if (!CronExpression.isValidExpression(cron)) {
                cron = DEFAULTS.autoBulkCron();
            }
            return new Settings(
                    text(values.get(API_KEY), DEFAULTS.apiKey()),
                    parseBoolean(values.get(QUERY_ENABLED), DEFAULTS.queryEnabled()),
                    clamp(parseInt(values.get(MAX_AGE_IN_DAYS), DEFAULTS.maxAgeInDays()), 1, 365),
                    clamp(parseInt(values.get(CACHE_TTL_SECONDS), DEFAULTS.cacheTtlSeconds()), 60, 86_400),
                    clamp(parseInt(values.get(TIMEOUT_MS), DEFAULTS.timeoutMs()), 500, 15_000),
                    parseBoolean(values.get(REPORT_ENABLED), DEFAULTS.reportEnabled()),
                    parseBoolean(values.get(REPORT_DRY_RUN), DEFAULTS.reportDryRun()),
                    clamp(parseInt(values.get(REPORT_COOLDOWN_HOURS), DEFAULTS.reportCooldownHours()), 1, 720),
                    parseBoolean(values.get(REPORT_EXCLUDE_ALLOWLIST), DEFAULTS.reportExcludeAllowlist()),
                    parseBoolean(values.get(AUTO_SINGLE_ENABLED), DEFAULTS.autoSingleEnabled()),
                    clamp(parseInt(values.get(AUTO_SINGLE_DAILY_CAP), DEFAULTS.autoSingleDailyCap()), 1, 10_000),
                    parseBoolean(values.get(AUTO_BULK_ENABLED), DEFAULTS.autoBulkEnabled()),
                    cron,
                    clamp(parseInt(values.get(QUOTA_RESERVE_THRESHOLD), DEFAULTS.quotaReserveThreshold()), 0, 5_000),
                    categories,
                    text(values.get(DEFAULT_COMMENT_TEMPLATE), DEFAULTS.defaultCommentTemplate())
            );
        } catch (Exception exception) {
            log.warn("Unable to load AbuseIPDB settings: {}", exception.getMessage());
            return cached == null ? DEFAULTS : cached;
        }
    }

    private Settings validate(Settings settings) throws BusinessException {
        if (settings.apiKey().length() > 512) {
            throw badRequest("AbuseIPDB API key is too long");
        }
        if (settings.maxAgeInDays() < 1 || settings.maxAgeInDays() > 365) {
            throw badRequest("maxAgeInDays must be between 1 and 365");
        }
        if (settings.cacheTtlSeconds() < 60 || settings.cacheTtlSeconds() > 86_400) {
            throw badRequest("cacheTtlSeconds must be between 60 and 86400");
        }
        if (settings.timeoutMs() < 500 || settings.timeoutMs() > 15_000) {
            throw badRequest("timeoutMs must be between 500 and 15000");
        }
        if (settings.reportCooldownHours() < 1 || settings.reportCooldownHours() > 720) {
            throw badRequest("reportCooldownHours must be between 1 and 720");
        }
        if (settings.autoSingleDailyCap() < 1 || settings.autoSingleDailyCap() > 10_000) {
            throw badRequest("autoSingleDailyCap must be between 1 and 10000");
        }
        if (settings.quotaReserveThreshold() < 0 || settings.quotaReserveThreshold() > 5_000) {
            throw badRequest("quotaReserveThreshold must be between 0 and 5000");
        }
        if (settings.autoBulkCron().isBlank() || !CronExpression.isValidExpression(settings.autoBulkCron())) {
            throw badRequest("autoBulkCron must be a valid 6-field Spring cron expression");
        }
        if (settings.defaultCategories().isEmpty()) {
            throw badRequest("At least one valid AbuseIPDB default category is required");
        }
        if (settings.defaultCommentTemplate().isBlank()) {
            throw badRequest("Default comment template is required");
        }
        if (settings.defaultCommentTemplate().length() > 1_024) {
            throw badRequest("Default comment template must not exceed 1024 characters");
        }
        return settings;
    }

    public static String formatCategories(List<Integer> categories) {
        return categories.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    public static List<Integer> parseCategories(String value, List<Integer> fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        List<Integer> parsed = Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> {
                    try {
                        return Integer.parseInt(s);
                    } catch (NumberFormatException ignored) {
                        return null;
                    }
                })
                .filter(id -> id != null && AbuseIpDbCategoryCatalog.isValid(id))
                .distinct()
                .sorted()
                .toList();
        return parsed.isEmpty() ? fallback : parsed;
    }

    private boolean parseBoolean(String value, boolean fallback) {
        return value == null || value.isBlank() ? fallback : Boolean.parseBoolean(value.trim());
    }

    private int parseInt(String value, int fallback) {
        try {
            return value == null || value.isBlank() ? fallback : Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private String text(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private BusinessException badRequest(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, message);
    }

    public record Settings(
            String apiKey,
            boolean queryEnabled,
            int maxAgeInDays,
            int cacheTtlSeconds,
            int timeoutMs,
            boolean reportEnabled,
            boolean reportDryRun,
            int reportCooldownHours,
            boolean reportExcludeAllowlist,
            boolean autoSingleEnabled,
            int autoSingleDailyCap,
            boolean autoBulkEnabled,
            String autoBulkCron,
            int quotaReserveThreshold,
            List<Integer> defaultCategories,
            String defaultCommentTemplate
    ) {
        public boolean hasApiKey() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    public record UpdateRequest(
            String apiKey,
            boolean clearApiKey,
            boolean queryEnabled,
            int maxAgeInDays,
            int cacheTtlSeconds,
            int timeoutMs,
            boolean reportEnabled,
            boolean reportDryRun,
            int reportCooldownHours,
            boolean reportExcludeAllowlist,
            boolean autoSingleEnabled,
            int autoSingleDailyCap,
            boolean autoBulkEnabled,
            String autoBulkCron,
            int quotaReserveThreshold,
            List<Integer> defaultCategories,
            String defaultCommentTemplate
    ) {
    }
}
