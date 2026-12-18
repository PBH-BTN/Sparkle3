package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.entity.GeoIpPermissiveEntry;
import com.ghostchu.btn.sparkle.entity.UserappsHeartbeat;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.GeoIpPermissiveMapper;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredTaskOutcome;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import com.ghostchu.btn.sparkle.util.IPAddressUtil;
import com.ghostchu.btn.sparkle.util.ipdb.IPDB;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import com.google.common.hash.Hashing;
import com.maxmind.geoip2.DatabaseReader;
import com.maxmind.geoip2.model.CityResponse;
import com.maxmind.geoip2.record.Subdivision;
import inet.ipaddr.IPAddress;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
@Slf4j
public class GeoIpPermissiveService
        extends ServiceImpl<GeoIpPermissiveMapper, GeoIpPermissiveEntry>
        implements IPPermissiveListRuleProvider {
    public static final String MODULE_ID = "geoip-permissive";
    public static final long DEFAULT_HEARTBEAT_WINDOW_MILLIS = 3_600_000L;
    private static final int HEARTBEAT_BATCH_SIZE = 5_000;
    private static final String ENTRY_CONTENT_KEY_PREFIX =
            "sparkle:analyse:geoip_permissive:entry:";
    private static final List<String> LOCATION_SUFFIXES = List.of(
            "特别行政区",
            "维吾尔自治区",
            "壮族自治区",
            "回族自治区",
            "自治区",
            "省",
            "市"
    );

    private final IPDBManager ipdbManager;
    private final GeoIpCatalogService geoIpCatalog;
    private final UserAppsHeartbeatMapper heartbeatMapper;
    private final AnalyseModuleConfigService moduleConfigService;
    private final RedisTemplate<String, String> redisTemplate;
    private final TaskStatusService taskStatusService;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicBoolean rerunRequested = new AtomicBoolean();
    private volatile GenerationStatus generationStatus = GenerationStatus.idle();

    public GeoIpPermissiveService(
            IPDBManager ipdbManager,
            GeoIpCatalogService geoIpCatalog,
            UserAppsHeartbeatMapper heartbeatMapper,
            AnalyseModuleConfigService moduleConfigService,
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redisTemplate,
            TaskStatusService taskStatusService
    ) {
        this.ipdbManager = ipdbManager;
        this.geoIpCatalog = geoIpCatalog;
        this.heartbeatMapper = heartbeatMapper;
        this.moduleConfigService = moduleConfigService;
        this.redisTemplate = redisTemplate;
        this.taskStatusService = taskStatusService;
        this.taskStatusService.ensure(geoIpTaskDefinition());
    }

    public List<GeoIpPermissiveEntry> listEntries() {
        return list(new LambdaQueryWrapper<GeoIpPermissiveEntry>()
                .orderByAsc(GeoIpPermissiveEntry::getId));
    }

    public GeoIpPermissiveEntry createEntry(
            String countryCode,
            String province,
            String city,
            boolean enabled,
            @Nullable Long operatorId
    ) throws BusinessException {
        Location location = normalizeLocation(countryCode, province, city);
        ensureUnique(location, null);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        GeoIpPermissiveEntry entry = new GeoIpPermissiveEntry()
                .setCountryCode(location.countryCode())
                .setProvince(location.province())
                .setCity(location.city())
                .setEnabled(enabled)
                .setIpv4Count(0)
                .setIpv6Count(0)
                .setCreatedAt(now)
                .setUpdatedAt(now)
                .setCreatedBy(operatorId)
                .setUpdatedBy(operatorId);
        save(entry);
        requestRefresh(operatorId);
        return entry;
    }

    public GeoIpPermissiveEntry updateEntry(
            long id,
            String countryCode,
            String province,
            String city,
            boolean enabled,
            @Nullable Long operatorId
    ) throws BusinessException {
        GeoIpPermissiveEntry entry = requireEntry(id);
        Location location = normalizeLocation(countryCode, province, city);
        ensureUnique(location, id);
        entry.setCountryCode(location.countryCode())
                .setProvince(location.province())
                .setCity(location.city())
                .setEnabled(enabled)
                .setIpv4Count(0)
                .setIpv6Count(0)
                .setLastGeneratedAt(null)
                .setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC))
                .setUpdatedBy(operatorId);
        updateById(entry);
        update(new LambdaUpdateWrapper<GeoIpPermissiveEntry>()
                .eq(GeoIpPermissiveEntry::getId, id)
                .set(GeoIpPermissiveEntry::getLastGeneratedAt, null));
        if (!enabled) {
            redisTemplate.delete(entryContentKey(id));
        }
        requestRefresh(operatorId);
        return entry;
    }

    public void deleteEntry(long id, @Nullable Long operatorId) throws BusinessException {
        requireEntry(id);
        removeById(id);
        redisTemplate.delete(entryContentKey(id));
        requestRefresh(operatorId);
    }

    public String getGeneratedEntryContent(long id) throws BusinessException {
        requireEntry(id);
        String content = redisTemplate.opsForValue().get(entryContentKey(id));
        return content == null ? "" : content;
    }

    public @NotNull GenerationStatus status() {
        return generationStatus;
    }

    public @NotNull GenerationStatus requestRefresh(@Nullable Long operatorId) {
        if (!running.compareAndSet(false, true)) {
            rerunRequested.set(true);
            return generationStatus;
        }
        OffsetDateTime startedAt = OffsetDateTime.now(ZoneOffset.UTC);
        generationStatus = GenerationStatus.started(startedAt, "MANUAL", operatorId);
        Thread.startVirtualThread(() -> {
            TaskStatusService.TaskExecution execution = taskStatusService.begin(
                    taskId(),
                    "MANUAL"
            );
            executeGeneration(
                    startedAt,
                    System.nanoTime(),
                    "MANUAL",
                    operatorId
            );
            finishTaskExecution(execution);
        });
        return generationStatus;
    }

    public void generateScheduled() {
        if (!running.compareAndSet(false, true)) {
            MonitoredTaskOutcome.skipped("GeoIP permissive list generation is already running");
            return;
        }
        OffsetDateTime startedAt = OffsetDateTime.now(ZoneOffset.UTC);
        generationStatus = GenerationStatus.started(startedAt, "SCHEDULED", null);
        executeGeneration(startedAt, System.nanoTime(), "SCHEDULED", null);
        GenerationStatus latest = generationStatus;
        if (latest.lastError() != null) {
            MonitoredTaskOutcome.failure(latest.lastError());
        } else if (latest.enabledEntries() == 0) {
            MonitoredTaskOutcome.skipped("No enabled GeoIP permissive regions");
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    @MonitoredScheduledTask(
            id = "geoip-permissive-startup",
            group = TaskGroup.STARTUP,
            nameKey = "admin.tasks.items.geoip-permissive-startup.name",
            descriptionKey = "admin.tasks.items.geoip-permissive-startup.description",
            scheduleType = TaskScheduleType.STARTUP
    )
    public void initializeGeneratedContent() {
        try {
            if (!moduleConfigService.isEnabled(MODULE_ID)) {
                clearCombinedOutput();
                MonitoredTaskOutcome.skipped("GeoIP permissive module is disabled");
                return;
            }
            if (Boolean.FALSE.equals(redisTemplate.hasKey(
                    RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VALUE.getKey()
            )) && count(new LambdaQueryWrapper<GeoIpPermissiveEntry>()
                    .eq(GeoIpPermissiveEntry::getEnabled, true)) > 0) {
                requestRefresh(null);
            } else {
                MonitoredTaskOutcome.skipped("GeoIP permissive cache already present or no enabled regions");
            }
        } catch (Exception exception) {
            MonitoredTaskOutcome.failure("Unable to initialize GeoIP permissive output");
            log.warn("Unable to initialize GeoIP permissive output: {}", exception.getMessage());
        }
    }

    private void executeGeneration(
            OffsetDateTime startedAt,
            long startedNanos,
            String trigger,
            @Nullable Long operatorId
    ) {
        try {
            if (!moduleConfigService.isEnabled(MODULE_ID)) {
                clearCombinedOutput();
                finishGeneration(startedAt, startedNanos, trigger, operatorId, 0, 0, 0, null);
                return;
            }
            List<GeoIpPermissiveEntry> enabledEntries = list(
                    new LambdaQueryWrapper<GeoIpPermissiveEntry>()
                            .eq(GeoIpPermissiveEntry::getEnabled, true)
                            .orderByAsc(GeoIpPermissiveEntry::getId)
            );
            if (enabledEntries.isEmpty()) {
                clearCombinedOutput();
                finishGeneration(startedAt, startedNanos, trigger, operatorId, 0, 0, 0, null);
                return;
            }

            long windowMillis = Math.max(
                    60_000L,
                    moduleConfigService.durationMillis(MODULE_ID, "duration", DEFAULT_HEARTBEAT_WINDOW_MILLIS)
            );
            OffsetDateTime end = OffsetDateTime.now(ZoneOffset.UTC);
            OffsetDateTime start = end.minus(Duration.ofMillis(windowMillis));

            Map<Long, Set<IPAddress>> entryIpv4 = new LinkedHashMap<>();
            Map<Long, Set<IPAddress>> entryIpv6 = new LinkedHashMap<>();
            enabledEntries.forEach(entry -> {
                entryIpv4.put(entry.getId(), new LinkedHashSet<>());
                entryIpv6.put(entry.getId(), new LinkedHashSet<>());
            });

            List<GeoIpPermissiveEntry> prioritizedEntries = enabledEntries.stream()
                    .sorted(Comparator
                            .comparingInt(GeoIpPermissiveService::specificity).reversed()
                            .thenComparing(GeoIpPermissiveEntry::getId))
                    .toList();

            Map<String, GeoLocationSnapshot> locationCache = new HashMap<>();
            Long afterId = null;
            while (true) {
                List<UserappsHeartbeat> batch = heartbeatMapper.selectActiveHeartbeatsBatch(
                        start,
                        end,
                        afterId,
                        HEARTBEAT_BATCH_SIZE
                );
                if (batch == null || batch.isEmpty()) {
                    break;
                }
                for (UserappsHeartbeat heartbeat : batch) {
                    collectHeartbeatMatches(
                            heartbeat,
                            enabledEntries,
                            entryIpv4,
                            entryIpv6,
                            locationCache
                    );
                }
                afterId = batch.getLast().getId();
                if (batch.size() < HEARTBEAT_BATCH_SIZE) {
                    break;
                }
            }

            OffsetDateTime generatedAt = OffsetDateTime.now(ZoneOffset.UTC);
            int matchedEntries = 0;
            for (GeoIpPermissiveEntry entry : enabledEntries) {
                List<IPAddress> ipv4 = sortedAddresses(entryIpv4.getOrDefault(entry.getId(), Set.of()));
                List<IPAddress> ipv6 = sortedAddresses(entryIpv6.getOrDefault(entry.getId(), Set.of()));
                String content = renderContent(entry, ipv4, ipv6);
                redisTemplate.opsForValue().set(entryContentKey(entry.getId()), content);
                update(new LambdaUpdateWrapper<GeoIpPermissiveEntry>()
                        .eq(GeoIpPermissiveEntry::getId, entry.getId())
                        .set(GeoIpPermissiveEntry::getIpv4Count, ipv4.size())
                        .set(GeoIpPermissiveEntry::getIpv6Count, ipv6.size())
                        .set(GeoIpPermissiveEntry::getLastGeneratedAt, generatedAt));
                if (!ipv4.isEmpty() || !ipv6.isEmpty()) {
                    matchedEntries++;
                }
            }

            Map<IPAddress, GeoIpPermissiveEntry> combinedIpv4 = new LinkedHashMap<>();
            Map<IPAddress, GeoIpPermissiveEntry> combinedIpv6 = new LinkedHashMap<>();
            for (GeoIpPermissiveEntry entry : prioritizedEntries) {
                for (IPAddress ip : sortedAddresses(entryIpv4.getOrDefault(entry.getId(), Set.of()))) {
                    combinedIpv4.putIfAbsent(ip, entry);
                }
                for (IPAddress ip : sortedAddresses(entryIpv6.getOrDefault(entry.getId(), Set.of()))) {
                    combinedIpv6.putIfAbsent(ip, entry);
                }
            }

            if (!moduleConfigService.isEnabled(MODULE_ID)) {
                clearCombinedOutput();
                finishGeneration(
                        startedAt,
                        startedNanos,
                        trigger,
                        operatorId,
                        enabledEntries.size(),
                        combinedIpv4.size(),
                        combinedIpv6.size(),
                        null
                );
                return;
            }

            String combinedContent = renderCombinedContent(combinedIpv4, combinedIpv6);
            writeCombinedOutput(combinedContent);
            finishGeneration(
                    startedAt,
                    startedNanos,
                    trigger,
                    operatorId,
                    enabledEntries.size(),
                    combinedIpv4.size(),
                    combinedIpv6.size(),
                    null
            );
            log.info(
                    "Generated GeoIP permissive list: {} entries, IPv4 IPs={}, IPv6 IPs={}, matched entries={}",
                    enabledEntries.size(),
                    combinedIpv4.size(),
                    combinedIpv6.size(),
                    matchedEntries
            );
        } catch (Exception exception) {
            log.error("Unable to generate GeoIP permissive list", exception);
            String message = exception.getMessage() == null
                    ? exception.getClass().getSimpleName()
                    : exception.getMessage();
            finishGeneration(startedAt, startedNanos, trigger, operatorId, 0, 0, 0, message);
        } finally {
            running.set(false);
            if (rerunRequested.getAndSet(false)) {
                Thread.startVirtualThread(() -> requestRefresh(operatorId));
            }
        }
    }

    private void collectHeartbeatMatches(
            UserappsHeartbeat heartbeat,
            List<GeoIpPermissiveEntry> entries,
            Map<Long, Set<IPAddress>> ipv4ByEntry,
            Map<Long, Set<IPAddress>> ipv6ByEntry,
            Map<String, GeoLocationSnapshot> locationCache
    ) {
        if (heartbeat == null || heartbeat.getIp() == null) {
            return;
        }
        InetAddress rawIp = heartbeat.getIp();
        IPAddress parsed = IPAddressUtil.getIPAddress(rawIp.getHostAddress());
        if (parsed == null) {
            return;
        }
        String cacheKey = parsed.toCompressedString();
        GeoLocationSnapshot location = locationCache.computeIfAbsent(
                cacheKey,
                ignored -> resolveLocation(heartbeat, entries)
        );
        if (location == null || location.countryIso() == null) {
            return;
        }
        for (GeoIpPermissiveEntry entry : entries) {
            if (!matches(entry, location)) {
                continue;
            }
            (parsed.isIPv4() ? ipv4ByEntry : ipv6ByEntry)
                    .get(entry.getId())
                    .add(parsed);
        }
    }

    private @Nullable GeoLocationSnapshot resolveLocation(
            UserappsHeartbeat heartbeat,
            List<GeoIpPermissiveEntry> entries
    ) {
        InetAddress ip = heartbeat.getIp();
        var stored = heartbeat.getGeoip();
        String countryIso = stored == null ? null : stored.getCountry();
        IPGeoData.CityData city = heartbeat.getLegacyCity();
        if (countryIso == null && ipdbManager != null) {
            var response = ipdbManager.queryIPDB(ip);
            var live = response == null || response.geoData() == null ? null : response.geoData().get();
            if (live != null && live.getCountry() != null) {
                countryIso = live.getCountry().getIso();
                city = live.getCity();
            }
        }
        if (countryIso == null || countryIso.isBlank()) {
            return null;
        }
        String normalizedCountry = countryIso.trim().toUpperCase(Locale.ROOT);
        Set<String> provinceNames = new LinkedHashSet<>();
        Set<String> cityNames = new LinkedHashSet<>();
        if (city != null) {
            addIfPresent(provinceNames, city.getCnProvince());
            addIfPresent(provinceNames, city.getSubdivisionIso());
            addIfPresent(cityNames, city.getCnCity());
            addIfPresent(cityNames, city.getName());
        } else if (stored != null && stored.getCity() != null && "CN".equals(normalizedCountry)) {
            var division = geoIpCatalog.lookupCnDivision(stored.getCity());
            if (division != null) {
                addIfPresent(provinceNames, division.province());
                addIfPresent(cityNames, division.city());
            }
        }

        boolean needsDetailedLookup = entries.stream()
                .anyMatch(entry -> entry.getCountryCode().equalsIgnoreCase(normalizedCountry)
                        && (!isBlank(entry.getProvince()) || !isBlank(entry.getCity()))
                        && (!isChineseRegion(normalizedCountry) || provinceNames.isEmpty() || cityNames.isEmpty()));
        if (needsDetailedLookup) {
            enrichFromWorldCityDatabase(ip, provinceNames, cityNames);
            if (cityNames.isEmpty() && stored != null && stored.getCity() != null && !"CN".equals(normalizedCountry)) {
                var worldCity = geoIpCatalog.lookupWorldCity(stored.getCity());
                if (worldCity != null && normalizedCountry.equalsIgnoreCase(worldCity.countryIso())) {
                    addIfPresent(cityNames, worldCity.name());
                }
            }
        }
        return new GeoLocationSnapshot(
                normalizedCountry,
                Set.copyOf(provinceNames),
                Set.copyOf(cityNames)
        );
    }

    private void enrichFromWorldCityDatabase(
            InetAddress ip,
            Set<String> provinceNames,
            Set<String> cityNames
    ) {
        if (ipdbManager == null) {
            return;
        }
        IPDB ipdb = ipdbManager.getIpdb();
        if (ipdb == null) {
            return;
        }
        DatabaseReader cityReader = ipdb.getMmdbCity();
        if (cityReader == null) {
            return;
        }
        try {
            CityResponse response = cityReader.tryCity(ip).orElse(null);
            if (response == null) {
                return;
            }
            for (Subdivision subdivision : response.getSubdivisions()) {
                addIfPresent(provinceNames, subdivision.getName());
                addIfPresent(provinceNames, subdivision.getIsoCode());
                if (subdivision.getNames() != null) {
                    subdivision.getNames().values().forEach(name -> addIfPresent(provinceNames, name));
                }
            }
            if (response.getCity() != null) {
                addIfPresent(cityNames, response.getCity().getName());
                if (response.getCity().getNames() != null) {
                    response.getCity().getNames().values().forEach(name -> addIfPresent(cityNames, name));
                }
            }
        } catch (Exception exception) {
            log.debug("Unable to enrich GeoIP city details for {}: {}", ip.getHostAddress(), exception.getMessage());
        }
    }

    boolean matches(GeoIpPermissiveEntry entry, GeoLocationSnapshot location) {
        if (location == null || location.countryIso() == null) {
            return false;
        }
        if (!entry.getCountryCode().equalsIgnoreCase(location.countryIso())) {
            return false;
        }
        if (!isBlank(entry.getProvince()) && !matchesName(entry.getProvince(), location.provinceNames())) {
            return false;
        }
        if (!isBlank(entry.getCity()) && !matchesName(entry.getCity(), location.cityNames())) {
            return false;
        }
        return true;
    }

    private boolean matchesName(String expected, Set<String> candidates) {
        String normalizedExpected = normalizeName(expected);
        if (normalizedExpected.isEmpty()) {
            return false;
        }
        return candidates.stream()
                .map(this::normalizeName)
                .anyMatch(normalizedExpected::equals);
    }

    String normalizeName(String value) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", "");
        for (String suffix : LOCATION_SUFFIXES) {
            if (normalized.endsWith(suffix) && normalized.length() > suffix.length()) {
                return normalized.substring(0, normalized.length() - suffix.length());
            }
        }
        return normalized;
    }

    String renderContent(
            GeoIpPermissiveEntry entry,
            List<IPAddress> ipv4,
            List<IPAddress> ipv6
    ) {
        StringBuilder content = new StringBuilder();
        String comment = " # " + rangeDescription(entry);
        ipv4.forEach(ip -> content
                .append(ip.toCompressedString())
                .append(comment)
                .append('\n'));
        ipv6.forEach(ip -> content
                .append(ip.toCompressedString())
                .append(comment)
                .append('\n'));
        return content.toString().stripTrailing();
    }

    private String renderCombinedContent(
            Map<IPAddress, GeoIpPermissiveEntry> combinedIpv4,
            Map<IPAddress, GeoIpPermissiveEntry> combinedIpv6
    ) {
        StringBuilder content = new StringBuilder();
        combinedIpv4.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(pair -> content
                        .append(pair.getKey().toCompressedString())
                        .append(" # ")
                        .append(rangeDescription(pair.getValue()))
                        .append('\n'));
        combinedIpv6.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(pair -> content
                        .append(pair.getKey().toCompressedString())
                        .append(" # ")
                        .append(rangeDescription(pair.getValue()))
                        .append('\n'));
        return content.toString().stripTrailing();
    }

    private String rangeDescription(GeoIpPermissiveEntry entry) {
        StringBuilder label = new StringBuilder("Sparkle3 GeoIP 宽容 | ")
                .append(entry.getCountryCode());
        boolean hasProvince = !isBlank(entry.getProvince());
        boolean hasCity = !isBlank(entry.getCity());
        if (hasProvince) {
            label.append(' ').append(entry.getProvince());
        }
        if (hasCity) {
            label.append(" / ").append(entry.getCity());
        }
        return label.toString();
    }

    private List<IPAddress> sortedAddresses(Set<IPAddress> addresses) {
        if (addresses.isEmpty()) {
            return List.of();
        }
        List<IPAddress> list = new ArrayList<>(addresses);
        list.sort(Comparator.naturalOrder());
        return List.copyOf(list);
    }

    private static int specificity(GeoIpPermissiveEntry entry) {
        int score = 1;
        if (!isBlank(entry.getProvince())) {
            score += 2;
        }
        if (!isBlank(entry.getCity())) {
            score += 4;
        }
        return score;
    }

    private void writeCombinedOutput(String content) {
        String version = Hashing.crc32c()
                .hashString(content, StandardCharsets.UTF_8)
                .toString();
        redisTemplate.opsForValue().set(
                RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VALUE.getKey(),
                content
        );
        redisTemplate.opsForValue().set(
                RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VERSION.getKey(),
                version
        );
    }

    private void clearCombinedOutput() {
        redisTemplate.delete(List.of(
                RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VALUE.getKey(),
                RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VERSION.getKey()
        ));
    }

    private void finishGeneration(
            OffsetDateTime startedAt,
            long startedNanos,
            String trigger,
            @Nullable Long operatorId,
            int entries,
            int ipv4Count,
            int ipv6Count,
            @Nullable String error
    ) {
        generationStatus = new GenerationStatus(
                false,
                startedAt,
                OffsetDateTime.now(ZoneOffset.UTC),
                Duration.ofNanos(System.nanoTime() - startedNanos).toMillis(),
                entries,
                ipv4Count,
                ipv6Count,
                trigger,
                operatorId,
                error
        );
    }

    private void finishTaskExecution(TaskStatusService.TaskExecution execution) {
        GenerationStatus status = generationStatus;
        if (status.lastError() != null) {
            execution.failure(status.lastError());
        } else {
            execution.success(
                    "Generated " + status.enabledEntries() + " regions, "
                            + status.ipv4Count() + " IPv4 IPs and "
                            + status.ipv6Count() + " IPv6 IPs"
            );
        }
    }

    private TaskDefinition geoIpTaskDefinition() {
        return TaskDefinition.event(
                taskId(),
                TaskGroup.ANALYSIS,
                "admin.modules.items." + MODULE_ID + ".name",
                "admin.modules.items." + MODULE_ID + ".description"
        );
    }

    private String taskId() {
        return "analysis-" + MODULE_ID;
    }

    private Location normalizeLocation(String countryCode, String province, String city)
            throws BusinessException {
        String normalizedCountry = countryCode == null || countryCode.isBlank()
                ? "CN"
                : countryCode.trim().toUpperCase(Locale.ROOT);
        String normalizedProvince = province == null ? "" : province.trim();
        String normalizedCity = city == null ? "" : city.trim();
        if (!normalizedCountry.matches("[A-Z]{2}")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Country code must contain two letters");
        }
        if (normalizedProvince.length() > 100) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Province must not exceed 100 characters");
        }
        if (normalizedCity.length() > 100) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "City must not exceed 100 characters");
        }
        return new Location(normalizedCountry, normalizedProvince, normalizedCity);
    }

    private void ensureUnique(Location location, @Nullable Long excludedId)
            throws BusinessException {
        LambdaQueryWrapper<GeoIpPermissiveEntry> query =
                new LambdaQueryWrapper<GeoIpPermissiveEntry>()
                        .eq(GeoIpPermissiveEntry::getCountryCode, location.countryCode())
                        .eq(GeoIpPermissiveEntry::getProvince, location.province())
                        .eq(GeoIpPermissiveEntry::getCity, location.city())
                        .ne(excludedId != null, GeoIpPermissiveEntry::getId, excludedId);
        if (count(query) > 0) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "This GeoIP region already exists");
        }
    }

    private GeoIpPermissiveEntry requireEntry(long id) throws BusinessException {
        GeoIpPermissiveEntry entry = getById(id);
        if (entry == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND,
                    "GeoIP permissive entry not found");
        }
        return entry;
    }

    private static boolean isChineseRegion(String countryIso) {
        return "CN".equalsIgnoreCase(countryIso)
                || "TW".equalsIgnoreCase(countryIso)
                || "HK".equalsIgnoreCase(countryIso)
                || "MO".equalsIgnoreCase(countryIso);
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.isBlank();
    }

    private static void addIfPresent(Set<String> target, @Nullable String value) {
        if (value != null && !value.isBlank()) {
            target.add(value.trim());
        }
    }

    private String entryContentKey(long id) {
        return ENTRY_CONTENT_KEY_PREFIX + id;
    }

    @Override
    public String getVersion() {
        return redisTemplate.opsForValue()
                .get(RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VERSION.getKey());
    }

    @Override
    public String getContent() {
        return redisTemplate.opsForValue()
                .get(RedisKeyConstant.ANALYSE_GEOIP_PERMISSIVE_VALUE.getKey());
    }

    public record GenerationStatus(
            @Schema(description = "Running.")
            boolean running,
            @Schema(description = "Last Started At as an ISO 8601 date-time.")
            OffsetDateTime lastStartedAt,
            @Schema(description = "Last Finished At as an ISO 8601 date-time.")
            OffsetDateTime lastFinishedAt,
            @Schema(description = "Last Duration Ms.")
            long lastDurationMs,
            @Schema(description = "Enabled Entries.")
            int enabledEntries,
            @Schema(description = "Ipv4 Count.")
            int ipv4Count,
            @Schema(description = "Ipv6 Count.")
            int ipv6Count,
            @Schema(description = "Trigger.")
            String trigger,
            @Schema(description = "Triggered By.")
            Long triggeredBy,
            @Schema(description = "Last Error.")
            String lastError
    ) {
        private static GenerationStatus idle() {
            return new GenerationStatus(
                    false,
                    null,
                    null,
                    0,
                    0,
                    0,
                    0,
                    null,
                    null,
                    null
            );
        }

        private static GenerationStatus started(
                OffsetDateTime startedAt,
                String trigger,
                @Nullable Long operatorId
        ) {
            return new GenerationStatus(
                    true,
                    startedAt,
                    null,
                    0,
                    0,
                    0,
                    0,
                    trigger,
                    operatorId,
                    null
            );
        }
    }

    record GeoLocationSnapshot(String countryIso, Set<String> provinceNames, Set<String> cityNames) {
    }

    private record Location(String countryCode, String province, String city) {
    }
}
