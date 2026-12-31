package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.DatabaseConfigModels.ConfigEntry;
import com.ghostchu.btn.sparkle.controller.admin.dto.DatabaseConfigModels.ConfigSummary;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.AppConfigEntry;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.mail.MailAuditService;
import com.ghostchu.btn.sparkle.mapper.AppConfigEntryMapper;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@Slf4j
public class DatabaseConfigService {
    public static final Set<String> HOT_RELOAD_KEYS = Set.of(
            CareerDeduplicationService.RETENTION_DAYS_KEY,
            "sparkle.homepage.network-traffic-enabled",
            "sparkle.homepage.network-traffic-staff-only",
            "sparkle.homepage.total-loss-staff-only",
            "sparkle.homepage.reported-staff-only",
            "sparkle.homepage.confirmed-staff-only",
            "sparkle.homepage.activity-staff-only",
            "sparkle.homepage.average-loss-staff-only",
            "sparkle.ping.config.min-protocol-version",
            "sparkle.ping.config.max-protocol-version",
            "sparkle.ping.query-ip.pow-captcha",
            "sparkle.client-discovery.enabled",
            "sparkle.ip-tags.auto-approve-threshold",
            "sparkle.ip-tags.user-tag-expire-ms",
            "sparkle.swarm-statistics-track.enabled",
            "sparkle.swarm-statistics-track.window-days",
            "sparkle.homepage-statistics-refresh.modules.ban-history.enabled",
            "sparkle.homepage-statistics-refresh.modules.ban-history.schedule",
            "sparkle.homepage-statistics-refresh.modules.ban-history.refresh-interval-minutes",
            "sparkle.homepage-statistics-refresh.modules.active-apps.enabled",
            "sparkle.homepage-statistics-refresh.modules.active-apps.schedule",
            "sparkle.homepage-statistics-refresh.modules.active-apps.refresh-interval-minutes",
            "sparkle.homepage-statistics-refresh.modules.swarm-tracker.enabled",
            "sparkle.homepage-statistics-refresh.modules.swarm-tracker.schedule",
            "sparkle.homepage-statistics-refresh.modules.swarm-tracker.refresh-interval-minutes",
            "sparkle.homepage-statistics-refresh.modules.torrents.enabled",
            "sparkle.homepage-statistics-refresh.modules.torrents.schedule",
            "sparkle.homepage-statistics-refresh.modules.torrents.refresh-interval-minutes",
            "sparkle.homepage-statistics-refresh.modules.network-charts.enabled",
            "sparkle.homepage-statistics-refresh.modules.network-charts.schedule",
            "sparkle.homepage-statistics-refresh.modules.network-charts.refresh-interval-minutes",
            "sparkle.homepage-statistics-refresh.modules.companion-charts.enabled",
            "sparkle.homepage-statistics-refresh.modules.companion-charts.schedule",
            "sparkle.homepage-statistics-refresh.modules.companion-charts.refresh-interval-minutes",
            "sparkle.homepage-statistics-refresh.modules.ip-flags.enabled",
            "sparkle.homepage-statistics-refresh.modules.ip-flags.schedule",
            "sparkle.homepage-statistics-refresh.modules.ip-flags.refresh-interval-minutes",
            "sparkle.homepage-statistics-refresh.modules.ban-trends.enabled",
            "sparkle.homepage-statistics-refresh.modules.ban-trends.schedule",
            "sparkle.homepage-statistics-refresh.modules.ban-trends.refresh-interval-minutes",
            "sparkle.analyse.geoip-city-blacklist.enabled",
            "sparkle.analyse.geoip-city-blacklist.schedule",
            "sparkle.analyse.geoip-permissive.enabled",
            "sparkle.analyse.geoip-permissive.schedule",
            "sparkle.analyse.geoip-permissive.duration",
            "sparkle.analyse.mass-download-monitor.enabled",
            "sparkle.analyse.mass-download-monitor.schedule",
            "sparkle.analyse.mass-download-monitor.duration",
            "sparkle.analyse.mass-download-monitor.ipv4-prefix",
            "sparkle.analyse.mass-download-monitor.ipv6-prefix",
            "sparkle.analyse.mass-download-monitor.threshold-download",
            "sparkle.user-contact-email.subject-template",
            "sparkle.user-contact-email.content-template",
            "sparkle.footer.config"
    );
    private static final String TABLE = "app_config_entries";
    private static final Duration CONFIG_CACHE_TTL = Duration.ofMinutes(5);

    private final AppConfigEntryMapper configMapper;
    private final Environment environment;
    private final RedisTemplate<String, String> redisTemplate;

    public DatabaseConfigService(
            AppConfigEntryMapper configMapper,
            Environment environment,
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redisTemplate
    ) {
        this.configMapper = configMapper;
        this.environment = environment;
        this.redisTemplate = redisTemplate;
    }

    public @NotNull List<ConfigEntry> list(String keyword, String group) {
        String term = keyword == null ? "" : keyword.trim();
        String selectedGroup = group == null ? "" : group.trim();
        QueryWrapper<AppConfigEntry> wrapper = new QueryWrapper<>();
        if (!term.isBlank()) {
            wrapper.and(query -> query
                    .like("config_key", term)
                    .or()
                    .like("config_value", term));
        }
        if (!selectedGroup.isBlank()) {
            wrapper.eq("config_group", selectedGroup);
        }
        wrapper.orderByAsc("config_group").orderByAsc("config_key");
        return configMapper.selectList(wrapper).stream()
                .filter(entry -> !isRetiredInAdmin(entry.getConfigKey()))
                .map(this::toEntry)
                .toList();
    }

    public @NotNull ConfigSummary summary() {
        List<AppConfigEntry> entries = configMapper.selectList(null).stream()
                .filter(entry -> !isRetiredInAdmin(entry.getConfigKey()))
                .toList();
        long yamlEntries = entries.stream().filter(item -> "yaml".equals(item.getSource())).count();
        long sensitiveEntries = entries.stream().filter(item -> Boolean.TRUE.equals(item.getSensitive())).count();
        long hotEntries = entries.stream().filter(item -> isHotReload(item.getConfigKey())).count();
        List<String> groups = entries.stream().map(AppConfigEntry::getConfigGroup)
                .distinct().sorted().toList();
        OffsetDateTime lastUpdatedAt = entries.stream()
                .map(AppConfigEntry::getUpdatedAt)
                .filter(java.util.Objects::nonNull)
                .max(OffsetDateTime::compareTo)
                .orElse(null);
        return new ConfigSummary(
                entries.size(),
                yamlEntries,
                entries.size() - yamlEntries,
                sensitiveEntries,
                hotEntries,
                groups,
                lastUpdatedAt
        );
    }

    public @NotNull ConfigEntry update(String key, String value, @Nullable Long operatorId)
            throws BusinessException {
        if (key == null || key.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Config key is required");
        }
        if (value == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Config value is required");
        }
        if (isExcludedKey(key)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Datasource and schema migration configuration cannot be changed here");
        }
        AppConfigEntry row = configMapper.selectById(key);
        if (row == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Config key not found");
        }
        if (Boolean.TRUE.equals(row.getSensitive())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Sensitive configuration is read-only");
        }
        if (isRetiredInAdmin(key)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "This setting has been retired");
        }
        validateValueType(row.getValueType(), value);
        if (BtClassifierService.KEY.equals(key)) BtClassifierService.parse(value);
        if (CareerDeduplicationService.RETENTION_DAYS_KEY.equals(key)
                && !CareerDeduplicationService.validRetentionDays(value)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Statistics deduplication retention must be a whole number between 7 and 3650 days");
        }
        if (MailAuditService.BCC_ADDRESS_KEY.equals(key)) {
            MailAuditService.validateBccAddress(value.strip());
        }
        row.setConfigValue(value)
                .setSource("database")
                .setUpdatedAt(OffsetDateTime.now())
                .setUpdatedBy(operatorId);
        configMapper.updateById(row);
        evictAfterCommit(key);
        return new ConfigEntry(
                key,
                row.getConfigGroup(),
                value,
                row.getValueType(),
                false,
                isHotReload(key),
                false,
                "database",
                OffsetDateTime.now(),
                operatorId
        );
    }

    public @NotNull Map<String, String> getRawValues(@NotNull List<String> keys) {
        List<String> requestedKeys = keys.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (requestedKeys.isEmpty()) return Map.of();

        // Read with the bound connection so the transaction sees its own changes.
        boolean useCache = !TransactionSynchronizationManager.isActualTransactionActive();
        Map<String, String> cachedValues = useCache ? readCachedValues(requestedKeys) : Map.of();
        List<String> missingKeys = requestedKeys.stream()
                .filter(key -> !cachedValues.containsKey(key))
                .toList();
        Map<String, String> databaseValues = loadDatabaseValues(missingKeys);
        if (useCache) {
            cacheValues(databaseValues);
        }

        Map<String, String> values = new LinkedHashMap<>();
        for (String key : requestedKeys) {
            if (cachedValues.containsKey(key)) {
                values.put(key, cachedValues.get(key));
            } else if (databaseValues.containsKey(key)) {
                values.put(key, databaseValues.get(key));
            }
        }
        return values;
    }

    public void updateSensitive(String key, String value, @Nullable Long operatorId)
            throws BusinessException {
        if (key == null || key.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Config key is required");
        }
        if (value == null || value.length() > 1_048_576) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Sensitive config value is invalid");
        }
        if (isExcludedKey(key)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Datasource and schema migration configuration cannot be changed here");
        }
        AppConfigEntry row = configMapper.selectById(key);
        if (row == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Config key not found");
        }
        if (!Boolean.TRUE.equals(row.getSensitive())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Config key is not marked as sensitive");
        }
        row.setConfigValue(value)
                .setSource("database")
                .setUpdatedAt(OffsetDateTime.now())
                .setUpdatedBy(operatorId);
        configMapper.updateById(row);
        evictAfterCommit(key);
    }

    private ConfigEntry toEntry(AppConfigEntry entry) {
        String key = entry.getConfigKey();
        String rawValue = entry.getConfigValue();
        boolean sensitive = Boolean.TRUE.equals(entry.getSensitive());
        boolean hotReload = isHotReload(key);
        boolean environmentOverride = false;
        if (!sensitive) {
            environmentOverride = hasExternalOverride(key, rawValue);
        }
        return new ConfigEntry(
                key,
                entry.getConfigGroup(),
                sensitive ? null : rawValue,
                entry.getValueType(),
                sensitive,
                hotReload,
                environmentOverride,
                entry.getSource(),
                entry.getUpdatedAt(),
                entry.getUpdatedBy()
        );
    }

    private void validateValueType(String type, String value) throws BusinessException {
        if ("boolean".equals(type) && !("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value))) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Config value must be true or false");
        }
        if ("number".equals(type)) {
            try {
                new BigDecimal(value.trim());
            } catch (NumberFormatException exception) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Config value must be numeric");
            }
        }
    }

    public boolean isHotReload(String key) {
        if (Set.of("sparkle.exports.directory",
                "sparkle.ai.moderation.comment-reaudit-cron",
                "sparkle.ai.moderation.worker-delay-ms",
                "sparkle.ai.moderation.worker-initial-delay-ms").contains(key)) {
            return false;
        }
        return BtExtensionService.KEY.equals(key) || BtClassifierService.KEY.equals(key) || HOT_RELOAD_KEYS.contains(key)
                || key.startsWith("sparkle.ping.")
                || "sparkle.root-url".equals(key)
                || "sparkle.chn-root-url".equals(key)
                || "sparkle.auto-route-enabled".equals(key)
                || "sparkle.chn-route-isps".equals(key)
                || "sparkle.chn-route-provinces".equals(key)
                || key.startsWith("sparkle.captcha.pow.")
                || key.startsWith("sparkle.query.query-ip.")
                || key.startsWith("sparkle.ranking.weight.")
                || key.startsWith("sparkle.ranking.ban.")
                || key.startsWith("sparkle.admin.user-ip-warning.")
                || key.startsWith("sparkle.measure.")
                || key.startsWith("sparkle.github-sync.")
                || key.startsWith("sparkle.github-community.")
                || key.startsWith("sparkle.afdian.")
                || key.startsWith("sparkle.memberships.")
                || key.startsWith("sparkle.exports.")
                || key.startsWith("sparkle.security.")
                || key.startsWith("sparkle.userapp.auto-account.")
                || key.startsWith("sparkle.banhistory.")
                || key.startsWith("sparkle.points.")
                || key.startsWith("sparkle.mail.")
                || key.startsWith("sparkle.ai.")
                || key.startsWith("sparkle.ip-query.")
                || key.startsWith("sparkle.version-alert.")
                || key.startsWith("sparkle.user-contact-email.")
                || key.startsWith("sparkle.analyse.")
                || key.startsWith("sparkle.retention.")
                || key.startsWith("sparkle.user-avatar.");
    }

    public boolean isExcludedKey(String key) {
        return !isManagedKey(key);
    }

    public static boolean isManagedKey(String key) {
        return key != null && key.startsWith("sparkle.");
    }

    public boolean isDeprecatedKey(String key) {
        return key.startsWith("sparkle.machine-learning.")
                || key.startsWith("sparkle.tracker.")
                || key.startsWith("sparkle.statistics.")
                || key.startsWith("sparkle.homepage-statistics-refresh.modules.bittorrent-traffic.")
                || key.startsWith("sparkle.homepage-statistics-refresh.modules.bittorrent-traffic-data.")
                || key.startsWith("sparkle.homepage-statistics-refresh.modules.bittorrent-traffic-rankings.")
                || "sparkle.analyse.overdownload-analyse.threshold".equals(key)
                || "sparkle.afdian.license-plan-ids".equals(key)
                || isRemovedUnimplementedConfigKey(key)
                || "sparkle.ranking.database-type".equals(key)
                || "sparkle.swarm-statistics-track.cron".equals(key)
                || "sparkle.swarm-statistics-track.duration".equals(key)
                || isRemovedPointConfigKey(key)
                || isRemovedHeartbeatQueueKey(key)
                || isRemovedHomepageStatisticsRefreshKey(key);
    }

    public static boolean isRemovedHomepageStatisticsRefreshKey(String key) {
        return key.startsWith("sparkle.homepage-statistics-refresh.modules.")
                && (key.endsWith(".refresh-interval-minutes")
                || "sparkle.homepage-statistics-refresh.modules.bittorrent-traffic.enabled".equals(key));
    }

    public static boolean isRemovedUnimplementedConfigKey(String key) {
        return switch (key) {
            case "sparkle.analyse.overdownload-analyse.use-materialized-view",
                 "sparkle.analyse.overdownload-analyse.materialized-view-refresh",
                 "sparkle.measure.enable",
                 "sparkle.measure.expired-after",
                 "sparkle.measure.globalping-result-retrieve-cron",
                 "sparkle.measure.globalping-start-measure-cron",
                 "sparkle.measure.prefix-length.ipv4",
                 "sparkle.measure.prefix-length.ipv6",
                 "sparkle.swarm-statistics-track.refresh-interval-minutes" -> true;
            default -> false;
        };
    }

    private boolean isRetiredInAdmin(String key) {
        return isDeprecatedKey(key) || Set.of(
                "sparkle.github-sync.org-name",
                "sparkle.github-sync.repository-name",
                "sparkle.github-sync.branch-name"
        ).contains(key);
    }

    public static boolean isRemovedHeartbeatQueueKey(String key) {
        return key.startsWith("sparkle.ping.heartbeat.queue.");
    }

    public static boolean isRemovedPointConfigKey(String key) {
        return key.startsWith("sparkle.analyse.points-once-rules.")
                || Set.of(
                        "sparkle.analyse.points-settings.new-ip-enabled",
                        "sparkle.analyse.points-settings.new-torrent-enabled",
                        "sparkle.analyse.points-settings.client-discovery-enabled",
                        "sparkle.analyse.points-fixed-rules.new-ip-points",
                        "sparkle.analyse.points-fixed-rules.new-ip-daily-cap"
                ).contains(key);
    }

    public boolean isSensitiveKey(String key) {
        String normalized = key.toLowerCase(Locale.ROOT);
        return normalized.contains("password")
                || normalized.contains("secret")
                || normalized.contains("token")
                || normalized.contains("credential")
                || normalized.contains("authorization")
                || normalized.contains("api-key")
                || normalized.contains("apikey")
                || normalized.contains("private-key")
                || normalized.endsWith(".dsn");
    }

    public String groupForKey(String key) {
        String[] parts = key.split("\\.");
        if (parts.length >= 2) {
            return parts[0] + "." + parts[1];
        }
        return parts[0];
    }

    public String typeForValue(String value) {
        if (value == null) return "string";
        String trimmed = value.trim();
        if ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed)) {
            return "boolean";
        }
        if (trimmed.matches("-?\\d+(\\.\\d+)?")) {
            return "number";
        }
        return "string";
    }

    public int insertIfMissing(String key, String value, String source) {
        int inserted = configMapper.insertIfAbsent(new AppConfigEntry()
                .setConfigKey(key)
                .setConfigValue(value)
                .setValueType(typeForValue(value))
                .setConfigGroup(groupForKey(key))
                .setSource(source)
                .setSensitive(isSensitiveKey(key))
                .setHotReload(isHotReload(key))
                .setUpdatedAt(OffsetDateTime.now()));
        if (inserted > 0) {
            evictAfterCommit(key);
        }
        return inserted;
    }

    public int upsertYamlValue(String key, String value) {
        AppConfigEntry existing = configMapper.selectById(key);
        if (existing == null) {
            return insertIfMissing(key, value, "yaml");
        }
        if (!Set.of("yaml", "sql-default").contains(existing.getSource())) {
            return 0;
        }
        String type = typeForValue(value);
        String group = groupForKey(key);
        boolean sensitive = isSensitiveKey(key);
        boolean hotReload = isHotReload(key);
        if (java.util.Objects.equals(existing.getConfigValue(), value)
                && java.util.Objects.equals(existing.getValueType(), type)
                && java.util.Objects.equals(existing.getConfigGroup(), group)
                && java.util.Objects.equals(existing.getSensitive(), sensitive)
                && java.util.Objects.equals(existing.getHotReload(), hotReload)) {
            return 0;
        }
        existing.setConfigValue(value)
                .setValueType(type)
                .setConfigGroup(group)
                .setSensitive(sensitive)
                .setHotReload(hotReload)
                .setUpdatedAt(OffsetDateTime.now());
        int updated = configMapper.updateById(existing);
        if (updated > 0) {
            evictAfterCommit(key);
        }
        return updated;
    }

    public boolean exists(String key) {
        return configMapper.selectById(key) != null;
    }

    public int overrideYamlValue(String key, String value) {
        AppConfigEntry entry = configMapper.selectById(key);
        if (entry == null || !Set.of("yaml", "sql-default").contains(entry.getSource())) {
            return 0;
        }
        entry.setConfigValue(value)
                .setSource("redis-migration")
                .setUpdatedAt(OffsetDateTime.now());
        int updated = configMapper.updateById(entry);
        if (updated > 0) {
            evictAfterCommit(key);
        }
        return updated;
    }

    public String getExternalOverride(String key, String databaseValue) {
        return hasExternalOverride(key, databaseValue) ? environment.getProperty(key) : null;
    }

    public boolean hasExternalOverride(String key, String databaseValue) {
        if (!(environment instanceof org.springframework.core.env.ConfigurableEnvironment configurable)) {
            String effectiveValue = environment.getProperty(key);
            return effectiveValue != null && !effectiveValue.equals(databaseValue);
        }
        Set<String> externalSources = Set.of(
                "commandLineArgs",
                "systemProperties",
                "systemEnvironment",
                "spring.application.json"
        );
        for (PropertySource<?> source : configurable.getPropertySources()) {
            if (!externalSources.contains(source.getName()) || !source.containsProperty(key)) {
                continue;
            }
            Object value = source.getProperty(key);
            return value != null && !String.valueOf(value).equals(databaseValue);
        }
        return false;
    }

    private Map<String, String> readCachedValues(List<String> keys) {
        List<String> cacheableKeys = keys.stream()
                .filter(key -> !isSensitiveKey(key))
                .toList();
        if (cacheableKeys.isEmpty()) {
            return Map.of();
        }
        try {
            HashOperations<String, String, String> hash = redisTemplate.opsForHash();
            List<String> cachedValues = hash.multiGet(
                    RedisKeyConstant.APP_CONFIG_VALUES.getKey(),
                    cacheableKeys
            );
            if (cachedValues == null) {
                return Map.of();
            }
            Map<String, String> result = new LinkedHashMap<>();
            for (int index = 0; index < cacheableKeys.size(); index++) {
                String value = cachedValues.get(index);
                if (value != null) {
                    result.put(cacheableKeys.get(index), value);
                }
            }
            return result;
        } catch (Exception exception) {
            log.debug("Unable to read business configuration from Redis", exception);
            return Map.of();
        }
    }

    private Map<String, String> loadDatabaseValues(List<String> keys) {
        if (keys.isEmpty()) {
            return Map.of();
        }
        Map<String, String> values = new LinkedHashMap<>();
        configMapper.selectBatchIds(keys).forEach(entry ->
                values.put(entry.getConfigKey(), entry.getConfigValue()));
        return values;
    }

    private void cacheValues(Map<String, String> values) {
        Map<String, String> cacheableValues = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (entry.getValue() == null || isSensitiveKey(entry.getKey())) {
                continue;
            }
            cacheableValues.put(entry.getKey(), entry.getValue());
        }
        if (cacheableValues.isEmpty()) {
            return;
        }
        String cacheKey = RedisKeyConstant.APP_CONFIG_VALUES.getKey();
        try {
            redisTemplate.opsForHash().putAll(cacheKey, cacheableValues);
            redisTemplate.expire(cacheKey, CONFIG_CACHE_TTL);
        } catch (Exception exception) {
            log.debug("Unable to cache business configuration in Redis", exception);
            deleteCache(cacheKey);
        }
    }

    private void evictAfterCommit(String key) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictCache(key);
                }
            });
            return;
        }
        evictCache(key);
    }

    private void evictCache(String key) {
        try {
            redisTemplate.opsForHash().delete(RedisKeyConstant.APP_CONFIG_VALUES.getKey(), key);
        } catch (Exception exception) {
            log.warn("Unable to evict business configuration from Redis", exception);
        }
    }

    private void deleteCache(String cacheKey) {
        try {
            redisTemplate.delete(cacheKey);
        } catch (Exception exception) {
            log.debug("Unable to delete incomplete business configuration cache", exception);
        }
    }
}
