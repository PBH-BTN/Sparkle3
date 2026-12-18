package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.SparkleApplication;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import com.ghostchu.btn.sparkle.util.ipdb.IPDB;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import de.siegmar.fastcsv.reader.CsvReader;
import de.siegmar.fastcsv.reader.NamedCsvRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * GeoIP catalog backed by Redis for large MMDB indexes (ASNs and world cities) and
 * minimal in-memory metadata for China divisions, countries, and GeoCN ISP/netType lists.
 *
 * <p>Caching scanned MMDB results in Redis both keeps Java heap overhead low and lets
 * restarts immediately serve cached options before background rescanning finishes.
 */
@Slf4j
@Service
public class GeoIpCatalogService {
    public static final String TASK_ID = "geoip-catalog-index-startup";
    public static final String DASHBOARD_CITY_PREFIX = "__geo__:";
    public static final String DASHBOARD_COUNTRY_PREFIX = "__geo_country__:";

    private static final Duration REDIS_TTL = Duration.ofDays(30);
    private static final int REDIS_WRITE_BATCH = 2_000;
    private static final int REDIS_SCAN_BATCH = 5_000;

    private static final TypeReference<List<CountryOption>> COUNTRY_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<WorldCityOption>> WORLD_CITY_LIST_TYPE = new TypeReference<>() {};

    public record CnDivision(
            long code,
            long parentCode,
            int deep,
            String name,
            String extName,
            String pinyin,
            String pinyinPrefix,
            @Nullable String province,
            @Nullable String city,
            @Nullable String district,
            String fullName
    ) {
    }

    public record CnDivisionNode(
            @Schema(description = "Numeric China administrative division code.")
            long code,
            @Schema(description = "Display name of the administrative division.")
            String name,
            @Schema(description = "Full hierarchical name of the administrative division.")
            String fullName,
            @Schema(description = "Pinyin spelling for search matching.")
            String pinyin,
            @Schema(description = "Child administrative divisions.")
            List<CnDivisionNode> children
    ) {
    }

    public record CountryOption(
            @Schema(description = "Two-letter ISO 3166-1 alpha-2 country/region code.")
            String iso,
            @Schema(description = "Display name of the country/region.")
            String name
    ) {
    }

    public record AsnOption(
            @Schema(description = "Autonomous system number.")
            long number,
            @Schema(description = "Organization name associated with the autonomous system.")
            String organization
    ) {
    }

    public record WorldCityOption(
            @Schema(description = "MaxMind GeoName city identifier.")
            long id,
            @Schema(description = "Display name of the city.")
            String name,
            @Schema(description = "Two-letter ISO country/region code.")
            String countryIso
    ) {
    }

    record SmallMetadata(
            Map<String, String> countryNames,
            List<CountryOption> countries,
            List<String> geoCnIsps,
            List<String> geoCnNetTypes
    ) {
        static SmallMetadata empty() {
            return new SmallMetadata(Map.of(), List.of(), List.of(), List.of());
        }
    }

    /** Only populated when Redis is unavailable (e.g. unit tests or Redis write failure). */
    record FallbackMemoryIndex(
            Map<Long, IPDB.WorldCityEntry> worldCities,
            Map<String, List<WorldCityOption>> worldCitiesByCountry,
            Map<Long, String> asnOrganizations,
            List<AsnOption> asnOptions
    ) {
    }

    private static final CnDivisionIndex SHARED_CN_INDEX = loadCnDivisionsFromClasspath();

    private final Map<Long, CnDivision> cnDivisions;
    private final List<CnDivisionNode> cnDivisionTree;
    private final Map<Long, List<Long>> cnDivisionDescendants;
    @Nullable
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    private volatile SmallMetadata smallMeta = SmallMetadata.empty();
    @Nullable
    private volatile FallbackMemoryIndex fallbackIndex = null;
    private volatile boolean ready = false;

    // Tiny bounded caches for hot hydration lookups so single-row lookups avoid repeated Redis round-trips.
    private final Cache<Long, Optional<String>> asnHotCache = CacheBuilder.newBuilder()
            .maximumSize(2_000)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build();
    private final Cache<Long, Optional<IPDB.WorldCityEntry>> worldCityHotCache = CacheBuilder.newBuilder()
            .maximumSize(2_000)
            .expireAfterAccess(Duration.ofMinutes(10))
            .build();

    @Autowired
    public GeoIpCatalogService(
            IPDBManager ipdbManager,
            TaskStatusService tasks,
            @Qualifier("stringStringRedisTemplate") @Nullable RedisTemplate<String, String> redisTemplate,
            ObjectMapper objectMapper
    ) {
        this.cnDivisions = SHARED_CN_INDEX.byCode();
        this.cnDivisionTree = SHARED_CN_INDEX.tree();
        this.cnDivisionDescendants = SHARED_CN_INDEX.descendants();
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;

        // Warm small metadata from Redis immediately so UI dropdowns work right after restart.
        if (loadSmallMetadataFromRedis()) {
            this.ready = true;
        }

        tasks.ensure(TaskDefinition.startup(
                TASK_ID,
                TaskGroup.STARTUP,
                "admin.tasks.items.geoip-catalog-index-startup.name",
                "admin.tasks.items.geoip-catalog-index-startup.description"
        ));
        Thread.ofVirtual().name("geoip-catalog-index").start(() -> buildMmdbCatalog(ipdbManager, tasks));
    }

    /** Constructor for tests with explicit in-memory catalog data (no Redis required). */
    GeoIpCatalogService(
            Map<String, String> countryNames,
            Map<Long, IPDB.WorldCityEntry> worldCities,
            Map<Long, String> asnOrganizations,
            Set<String> geoCnIsps,
            Set<String> geoCnNetTypes
    ) {
        this.cnDivisions = SHARED_CN_INDEX.byCode();
        this.cnDivisionTree = SHARED_CN_INDEX.tree();
        this.cnDivisionDescendants = SHARED_CN_INDEX.descendants();
        this.redisTemplate = null;
        this.objectMapper = new ObjectMapper();
        this.smallMeta = buildSmallMetadata(countryNames, geoCnIsps, geoCnNetTypes);
        this.fallbackIndex = buildFallbackMemoryIndex(worldCities, asnOrganizations, Map.of());
        this.ready = true;
    }

    /** Package-private constructor for unit tests verifying Redis-backed catalog behavior. */
    GeoIpCatalogService(
            IPDBManager ipdbManager,
            TaskStatusService tasks,
            RedisTemplate<String, String> redisTemplate,
            ObjectMapper objectMapper,
            boolean synchronous
    ) {
        this.cnDivisions = SHARED_CN_INDEX.byCode();
        this.cnDivisionTree = SHARED_CN_INDEX.tree();
        this.cnDivisionDescendants = SHARED_CN_INDEX.descendants();
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        if (loadSmallMetadataFromRedis()) {
            this.ready = true;
        }
        tasks.ensure(TaskDefinition.startup(
                TASK_ID,
                TaskGroup.STARTUP,
                "admin.tasks.items.geoip-catalog-index-startup.name",
                "admin.tasks.items.geoip-catalog-index-startup.description"
        ));
        if (synchronous) {
            buildMmdbCatalog(ipdbManager, tasks);
        } else {
            Thread.ofVirtual().name("geoip-catalog-index").start(() -> buildMmdbCatalog(ipdbManager, tasks));
        }
    }

    public static List<Long> expandStaticCnDivisionCodes(long code) {
        return SHARED_CN_INDEX.descendants().getOrDefault(code, List.of());
    }

    public boolean isReady() {
        return ready;
    }

    private boolean loadSmallMetadataFromRedis() {
        if (redisTemplate == null) {
            return false;
        }
        try {
            var ops = redisTemplate.opsForValue();
            String countriesJson = ops.get(RedisKeyConstant.GEOIP_CATALOG_COUNTRIES.getKey());
            String ispsJson = ops.get(RedisKeyConstant.GEOIP_CATALOG_ISPS.getKey());
            String netTypesJson = ops.get(RedisKeyConstant.GEOIP_CATALOG_NET_TYPES.getKey());
            if (countriesJson == null && ispsJson == null && netTypesJson == null) {
                return false;
            }
            List<CountryOption> countries = countriesJson == null
                    ? List.of()
                    : objectMapper.readValue(countriesJson, COUNTRY_LIST_TYPE);
            List<String> isps = ispsJson == null
                    ? List.of()
                    : objectMapper.readValue(ispsJson, STRING_LIST_TYPE);
            List<String> netTypes = netTypesJson == null
                    ? List.of()
                    : objectMapper.readValue(netTypesJson, STRING_LIST_TYPE);
            Map<String, String> countryMap = new LinkedHashMap<>(countries.size());
            for (CountryOption option : countries) {
                countryMap.put(option.iso(), option.name());
            }
            this.smallMeta = new SmallMetadata(Map.copyOf(countryMap), List.copyOf(countries), List.copyOf(isps), List.copyOf(netTypes));
            boolean hasFingerprint = ops.get(RedisKeyConstant.GEOIP_CATALOG_FINGERPRINT.getKey()) != null;
            log.info("Loaded GeoIP catalog metadata from Redis: {} countries, {} ISPs, {} netTypes (complete={})",
                    countries.size(), isps.size(), netTypes.size(), hasFingerprint);
            return hasFingerprint;
        } catch (Exception exception) {
            log.warn("Unable to warm GeoIP catalog metadata from Redis", exception);
            return false;
        }
    }

    private boolean isRedisCatalogUpToDate(String expectedFingerprint) {
        if (redisTemplate == null) {
            return false;
        }
        try {
            String cachedFingerprint = redisTemplate.opsForValue().get(RedisKeyConstant.GEOIP_CATALOG_FINGERPRINT.getKey());
            if (!expectedFingerprint.equals(cachedFingerprint)) {
                return false;
            }
            Boolean hasAsn = redisTemplate.hasKey(RedisKeyConstant.GEOIP_CATALOG_ASN_RANKED.getKey());
            Boolean hasCity = redisTemplate.hasKey(RedisKeyConstant.GEOIP_CATALOG_WORLD_CITY.getKey());
            return Boolean.TRUE.equals(hasAsn) && Boolean.TRUE.equals(hasCity);
        } catch (Exception exception) {
            log.warn("Unable to check GeoIP catalog Redis fingerprint", exception);
            return false;
        }
    }

    private void buildMmdbCatalog(IPDBManager ipdbManager, TaskStatusService tasks) {
        var execution = tasks.begin(TASK_ID, "STARTUP");
        try {
            IPDB ipdb = ipdbManager == null ? null : ipdbManager.getIpdb();
            if (ipdb == null) {
                log.warn("GeoIP database is not available; catalog index skipped");
                execution.skipped("GeoIP database unavailable");
                return;
            }
            String fingerprint = ipdb.catalogFingerprint();
            if (isRedisCatalogUpToDate(fingerprint)) {
                loadSmallMetadataFromRedis();
                log.info("GeoIP catalog in Redis is already up to date ({}); skipping MMDB rescan", fingerprint);
                execution.skipped("GeoIP catalog cache up to date");
                return;
            }

            long totalStartMs = System.currentTimeMillis();
            Exception firstError = null;
            boolean redisHealthy = redisTemplate != null;

            // Keep temporary fallback maps only if Redis cannot be used.
            Map<Long, IPDB.WorldCityEntry> fallbackCities = null;
            Map<Long, String> fallbackAsns = null;
            Map<Long, Integer> fallbackAsnCounts = null;

            // 1. GeoCN first (~0.9s; makes ISP & netType available immediately)
            try {
                long stepStart = System.currentTimeMillis();
                Set<String> isps = new TreeSet<>();
                Set<String> netTypes = new TreeSet<>();
                ipdb.collectGeoCnCatalogValues(isps, netTypes);
                List<String> ispList = isps.stream().filter(v -> !v.isBlank()).map(String::trim).distinct().sorted().toList();
                List<String> netTypeList = netTypes.stream().filter(v -> !v.isBlank()).map(String::trim).distinct().sorted().toList();
                SmallMetadata current = this.smallMeta;
                this.smallMeta = new SmallMetadata(current.countryNames(), current.countries(), ispList, netTypeList);
                if (redisHealthy) {
                    redisHealthy = writeStringValue(RedisKeyConstant.GEOIP_CATALOG_ISPS.getKey(), objectMapper.writeValueAsString(ispList))
                            && writeStringValue(RedisKeyConstant.GEOIP_CATALOG_NET_TYPES.getKey(), objectMapper.writeValueAsString(netTypeList));
                }
                log.info("GeoCN catalog indexed in {} ms: {} ISPs, {} netTypes",
                        System.currentTimeMillis() - stepStart, ispList.size(), netTypeList.size());
            } catch (Exception exception) {
                log.error("Unable to index GeoCN catalog", exception);
                firstError = exception;
            }

            // 2. GeoLite2-ASN second (~0.6s; written to Redis then released from heap)
            try {
                long stepStart = System.currentTimeMillis();
                Map<Long, String> asns = new HashMap<>();
                Map<Long, Integer> asnCounts = new HashMap<>();
                ipdb.collectAsnCatalog(asns, asnCounts);
                List<AsnOption> ranked = asns.entrySet().stream()
                        .map(entry -> new AsnOption(entry.getKey(), entry.getValue()))
                        .sorted(Comparator
                                .comparingInt((AsnOption a) -> asnCounts.getOrDefault(a.number(), 0))
                                .reversed()
                                .thenComparingLong(AsnOption::number))
                        .toList();
                boolean persisted = redisHealthy && persistAsnCatalogToRedis(asns, ranked);
                if (persisted) {
                    asnHotCache.invalidateAll();
                } else {
                    redisHealthy = false;
                    fallbackAsns = asns;
                    fallbackAsnCounts = asnCounts;
                    this.fallbackIndex = buildFallbackMemoryIndex(
                            fallbackCities == null ? Map.of() : fallbackCities,
                            fallbackAsns,
                            fallbackAsnCounts
                    );
                }
                log.info("GeoLite2-ASN catalog indexed in {} ms: {} ASNs (storage={})",
                        System.currentTimeMillis() - stepStart, asns.size(), persisted ? "redis" : "heap");
            } catch (Exception exception) {
                log.error("Unable to index GeoLite2-ASN catalog", exception);
                if (firstError == null) {
                    firstError = exception;
                }
            }

            // 3. GeoLite2-City last (~22s; written to Redis then released from heap)
            try {
                long stepStart = System.currentTimeMillis();
                Map<String, String> countries = new HashMap<>();
                Map<Long, IPDB.WorldCityEntry> cities = new HashMap<>();
                ipdb.collectWorldCityCatalog(countries, cities);
                SmallMetadata current = this.smallMeta;
                SmallMetadata updated = buildSmallMetadata(countries, Set.copyOf(current.geoCnIsps()), Set.copyOf(current.geoCnNetTypes()));
                this.smallMeta = updated;
                boolean persisted = redisHealthy
                        && writeStringValue(RedisKeyConstant.GEOIP_CATALOG_COUNTRIES.getKey(), objectMapper.writeValueAsString(updated.countries()))
                        && persistWorldCityCatalogToRedis(cities);
                if (persisted) {
                    worldCityHotCache.invalidateAll();
                    this.fallbackIndex = null;
                } else {
                    redisHealthy = false;
                    fallbackCities = cities;
                    this.fallbackIndex = buildFallbackMemoryIndex(
                            fallbackCities,
                            fallbackAsns == null ? Map.of() : fallbackAsns,
                            fallbackAsnCounts == null ? Map.of() : fallbackAsnCounts
                    );
                }
                log.info("GeoLite2-City catalog indexed in {} ms: {} countries, {} world cities (storage={})",
                        System.currentTimeMillis() - stepStart, countries.size(), cities.size(), persisted ? "redis" : "heap");
            } catch (Exception exception) {
                log.error("Unable to index GeoLite2-City catalog", exception);
                if (firstError == null) {
                    firstError = exception;
                }
            }

            if (firstError == null && redisHealthy) {
                writeStringValue(RedisKeyConstant.GEOIP_CATALOG_FINGERPRINT.getKey(), fingerprint);
            }

            log.info("GeoIP catalog finished in {} ms (storage={})",
                    System.currentTimeMillis() - totalStartMs, redisHealthy ? "redis" : "heap");
            if (firstError != null) {
                execution.failure(firstError);
            } else {
                execution.success();
            }
        } catch (Exception exception) {
            log.error("Unable to index GeoIP catalog", exception);
            execution.failure(exception);
        } finally {
            this.ready = true;
        }
    }

    private boolean writeStringValue(String key, String value) {
        if (redisTemplate == null) {
            return false;
        }
        try {
            redisTemplate.opsForValue().set(key, value, REDIS_TTL);
            return true;
        } catch (Exception exception) {
            log.warn("Failed to write Redis key {}", key, exception);
            return false;
        }
    }

    private boolean persistAsnCatalogToRedis(Map<Long, String> asns, List<AsnOption> ranked) {
        if (redisTemplate == null) {
            return false;
        }
        String suffix = ":tmp:" + UUID.randomUUID();
        String tmpHashKey = RedisKeyConstant.GEOIP_CATALOG_ASN_ORG.getKey() + suffix;
        String tmpListKey = RedisKeyConstant.GEOIP_CATALOG_ASN_RANKED.getKey() + suffix;
        try {
            // Write ASN -> organization hash in bounded batches
            var hashOps = redisTemplate.opsForHash();
            Map<String, String> batch = new HashMap<>(REDIS_WRITE_BATCH);
            for (Map.Entry<Long, String> entry : asns.entrySet()) {
                batch.put(Long.toString(entry.getKey()), entry.getValue());
                if (batch.size() >= REDIS_WRITE_BATCH) {
                    hashOps.putAll(tmpHashKey, batch);
                    batch.clear();
                }
            }
            if (!batch.isEmpty()) {
                hashOps.putAll(tmpHashKey, batch);
                batch.clear();
            }
            if (!asns.isEmpty()) {
                redisTemplate.expire(tmpHashKey, REDIS_TTL);
                redisTemplate.rename(tmpHashKey, RedisKeyConstant.GEOIP_CATALOG_ASN_ORG.getKey());
            } else {
                redisTemplate.delete(RedisKeyConstant.GEOIP_CATALOG_ASN_ORG.getKey());
            }

            // Write popularity-ranked ASN list ("number\torganization") in bounded batches
            var listOps = redisTemplate.opsForList();
            List<String> listBatch = new ArrayList<>(REDIS_WRITE_BATCH);
            for (AsnOption option : ranked) {
                listBatch.add(option.number() + "\t" + option.organization());
                if (listBatch.size() >= REDIS_WRITE_BATCH) {
                    listOps.rightPushAll(tmpListKey, listBatch);
                    listBatch.clear();
                }
            }
            if (!listBatch.isEmpty()) {
                listOps.rightPushAll(tmpListKey, listBatch);
                listBatch.clear();
            }
            if (!ranked.isEmpty()) {
                redisTemplate.expire(tmpListKey, REDIS_TTL);
                redisTemplate.rename(tmpListKey, RedisKeyConstant.GEOIP_CATALOG_ASN_RANKED.getKey());
            } else {
                redisTemplate.delete(RedisKeyConstant.GEOIP_CATALOG_ASN_RANKED.getKey());
            }
            return true;
        } catch (Exception exception) {
            log.warn("Failed to persist ASN catalog to Redis; falling back to heap", exception);
            safeDelete(tmpHashKey);
            safeDelete(tmpListKey);
            return false;
        }
    }

    private boolean persistWorldCityCatalogToRedis(Map<Long, IPDB.WorldCityEntry> cities) {
        if (redisTemplate == null) {
            return false;
        }
        String tmpHashKey = RedisKeyConstant.GEOIP_CATALOG_WORLD_CITY.getKey() + ":tmp:" + UUID.randomUUID();
        try {
            var hashOps = redisTemplate.opsForHash();
            Map<String, String> batch = new HashMap<>(REDIS_WRITE_BATCH);
            Map<String, List<WorldCityOption>> byCountry = new HashMap<>();

            for (IPDB.WorldCityEntry entry : cities.values()) {
                batch.put(Long.toString(entry.id()), entry.countryIso() + "\t" + entry.name());
                if (batch.size() >= REDIS_WRITE_BATCH) {
                    hashOps.putAll(tmpHashKey, batch);
                    batch.clear();
                }
                if (!"CN".equals(entry.countryIso())) {
                    byCountry.computeIfAbsent(entry.countryIso(), ignored -> new ArrayList<>())
                            .add(new WorldCityOption(entry.id(), entry.name(), entry.countryIso()));
                }
            }
            if (!batch.isEmpty()) {
                hashOps.putAll(tmpHashKey, batch);
                batch.clear();
            }
            if (!cities.isEmpty()) {
                redisTemplate.expire(tmpHashKey, REDIS_TTL);
                redisTemplate.rename(tmpHashKey, RedisKeyConstant.GEOIP_CATALOG_WORLD_CITY.getKey());
            } else {
                redisTemplate.delete(RedisKeyConstant.GEOIP_CATALOG_WORLD_CITY.getKey());
            }

            // Persist per-country city lists for non-CN dropdown search
            var valueOps = redisTemplate.opsForValue();
            String prefix = RedisKeyConstant.GEOIP_CATALOG_WORLD_CITY_COUNTRY_PREFIX.getKey();
            for (Map.Entry<String, List<WorldCityOption>> entry : byCountry.entrySet()) {
                List<WorldCityOption> list = entry.getValue();
                list.sort(Comparator.comparing(WorldCityOption::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparingLong(WorldCityOption::id));
                valueOps.set(prefix + entry.getKey(), objectMapper.writeValueAsString(list), REDIS_TTL);
            }
            return true;
        } catch (Exception exception) {
            log.warn("Failed to persist world city catalog to Redis; falling back to heap", exception);
            safeDelete(tmpHashKey);
            return false;
        }
    }

    private void safeDelete(String key) {
        if (redisTemplate == null) {
            return;
        }
        try {
            redisTemplate.delete(key);
        } catch (Exception ignored) {
        }
    }

    private static SmallMetadata buildSmallMetadata(
            Map<String, String> rawCountries,
            Set<String> rawGeoCnIsps,
            Set<String> rawGeoCnNetTypes
    ) {
        Map<String, String> countryNames = new LinkedHashMap<>();
        rawCountries.forEach((iso, name) -> {
            if (iso != null && !iso.isBlank() && name != null && !name.isBlank()) {
                countryNames.put(iso.trim().toUpperCase(Locale.ROOT), name.trim());
            }
        });
        List<CountryOption> countryOptions = countryNames.entrySet().stream()
                .map(entry -> new CountryOption(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing((CountryOption c) -> !"CN".equals(c.iso()))
                        .thenComparing(CountryOption::iso))
                .toList();

        List<String> geoCnIsps = rawGeoCnIsps.stream()
                .filter(v -> v != null && !v.isBlank())
                .map(String::trim)
                .distinct()
                .sorted()
                .toList();

        List<String> geoCnNetTypes = rawGeoCnNetTypes.stream()
                .filter(v -> v != null && !v.isBlank())
                .map(String::trim)
                .distinct()
                .sorted()
                .toList();

        return new SmallMetadata(Map.copyOf(countryNames), countryOptions, geoCnIsps, geoCnNetTypes);
    }

    private static FallbackMemoryIndex buildFallbackMemoryIndex(
            Map<Long, IPDB.WorldCityEntry> rawCities,
            Map<Long, String> rawAsns,
            Map<Long, Integer> asnNetworkCounts
    ) {
        Map<Long, IPDB.WorldCityEntry> worldCities = Map.copyOf(rawCities);
        Map<String, List<WorldCityOption>> citiesByCountryMutable = new HashMap<>();
        for (IPDB.WorldCityEntry entry : worldCities.values()) {
            citiesByCountryMutable
                    .computeIfAbsent(entry.countryIso(), ignored -> new ArrayList<>())
                    .add(new WorldCityOption(entry.id(), entry.name(), entry.countryIso()));
        }
        Map<String, List<WorldCityOption>> citiesByCountry = new HashMap<>();
        citiesByCountryMutable.forEach((iso, list) -> {
            list.sort(Comparator.comparing(WorldCityOption::name, String.CASE_INSENSITIVE_ORDER)
                    .thenComparingLong(WorldCityOption::id));
            citiesByCountry.put(iso, List.copyOf(list));
        });

        Map<Long, String> asnMap = Map.copyOf(rawAsns);
        List<AsnOption> asnOptions = asnMap.entrySet().stream()
                .map(entry -> new AsnOption(entry.getKey(), entry.getValue()))
                .sorted(Comparator
                        .comparingInt((AsnOption a) -> asnNetworkCounts.getOrDefault(a.number(), 0))
                        .reversed()
                        .thenComparingLong(AsnOption::number))
                .toList();

        return new FallbackMemoryIndex(worldCities, Map.copyOf(citiesByCountry), asnMap, asnOptions);
    }

    @Nullable
    public CnDivision lookupCnDivision(long code) {
        return cnDivisions.get(code);
    }

    public List<Long> expandCnDivisionCodes(long code) {
        return cnDivisionDescendants.getOrDefault(code, List.of());
    }

    public List<CnDivisionNode> getCnDivisionTree() {
        return cnDivisionTree;
    }

    @Nullable
    public String lookupCountryName(@Nullable String countryIso) {
        if (countryIso == null || countryIso.isBlank()) {
            return null;
        }
        String normalized = countryIso.trim().toUpperCase(Locale.ROOT);
        String name = smallMeta.countryNames().get(normalized);
        if (name != null) {
            return name;
        }
        if ("CN".equals(normalized)) {
            return "中国";
        }
        return null;
    }

    @Nullable
    public IPDB.WorldCityEntry lookupWorldCity(long geoNameId) {
        FallbackMemoryIndex mem = this.fallbackIndex;
        if (mem != null && !mem.worldCities().isEmpty()) {
            return mem.worldCities().get(geoNameId);
        }
        if (redisTemplate == null) {
            return null;
        }
        Optional<IPDB.WorldCityEntry> cached = worldCityHotCache.getIfPresent(geoNameId);
        if (cached != null) {
            return cached.orElse(null);
        }
        try {
            Object raw = redisTemplate.opsForHash().get(
                    RedisKeyConstant.GEOIP_CATALOG_WORLD_CITY.getKey(),
                    Long.toString(geoNameId)
            );
            IPDB.WorldCityEntry parsed = parseWorldCityValue(geoNameId, raw == null ? null : raw.toString());
            if (parsed != null || ready) {
                worldCityHotCache.put(geoNameId, Optional.ofNullable(parsed));
            }
            return parsed;
        } catch (Exception exception) {
            log.debug("Redis world city lookup failed for {}", geoNameId, exception);
            return null;
        }
    }

    @Nullable
    public String lookupAsnOrganization(long asn) {
        FallbackMemoryIndex mem = this.fallbackIndex;
        if (mem != null && !mem.asnOrganizations().isEmpty()) {
            return mem.asnOrganizations().get(asn);
        }
        if (redisTemplate == null) {
            return null;
        }
        Optional<String> cached = asnHotCache.getIfPresent(asn);
        if (cached != null) {
            return cached.orElse(null);
        }
        try {
            Object raw = redisTemplate.opsForHash().get(
                    RedisKeyConstant.GEOIP_CATALOG_ASN_ORG.getKey(),
                    Long.toString(asn)
            );
            String org = raw == null ? null : raw.toString();
            if (org != null || ready) {
                asnHotCache.put(asn, Optional.ofNullable(org));
            }
            return org;
        } catch (Exception exception) {
            log.debug("Redis ASN lookup failed for {}", asn, exception);
            return null;
        }
    }

    public List<CountryOption> getCountries() {
        return smallMeta.countries();
    }

    public List<String> getPrefilledIsps() {
        return smallMeta.geoCnIsps();
    }

    public List<String> getPrefilledNetTypes() {
        return smallMeta.geoCnNetTypes();
    }

    public List<AsnOption> searchAsns(@Nullable String rawQuery, int limit) {
        return searchAsns(rawQuery, 0, limit);
    }

    public List<AsnOption> searchAsns(@Nullable String rawQuery, int offset, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        int safeOffset = Math.max(0, offset);

        FallbackMemoryIndex mem = this.fallbackIndex;
        if (mem != null && !mem.asnOptions().isEmpty()) {
            return searchAsnsInMemory(mem, rawQuery, safeOffset, safeLimit);
        }
        if (redisTemplate == null) {
            return List.of();
        }

        try {
            String listKey = RedisKeyConstant.GEOIP_CATALOG_ASN_RANKED.getKey();
            if (rawQuery == null || rawQuery.isBlank()) {
                List<String> slice = redisTemplate.opsForList().range(listKey, safeOffset, (long) safeOffset + safeLimit - 1L);
                if (slice == null || slice.isEmpty()) {
                    return List.of();
                }
                List<AsnOption> result = new ArrayList<>(slice.size());
                for (String item : slice) {
                    AsnOption parsed = parseAsnLine(item);
                    if (parsed != null) {
                        result.add(parsed);
                    }
                }
                return result;
            }

            String trimmed = rawQuery.trim();
            String numericCandidate = trimmed.regionMatches(true, 0, "AS", 0, 2)
                    ? trimmed.substring(2).trim()
                    : trimmed;
            boolean numericOnly = numericCandidate.matches("[0-9]{1,10}");
            Long exactNumber = null;
            AsnOption exactMatch = null;
            if (numericOnly) {
                try {
                    exactNumber = Long.parseLong(numericCandidate);
                    String exactOrg = lookupAsnOrganization(exactNumber);
                    if (exactOrg != null) {
                        exactMatch = new AsnOption(exactNumber, exactOrg);
                    }
                } catch (NumberFormatException ignored) {
                }
            }

            String lower = trimmed.toLowerCase(Locale.ROOT);
            int needed = safeOffset + safeLimit;
            List<AsnOption> prefixMatches = new ArrayList<>();
            List<AsnOption> orgMatches = new ArrayList<>();

            long cursor = 0;
            while (true) {
                List<String> batch = redisTemplate.opsForList().range(listKey, cursor, cursor + REDIS_SCAN_BATCH - 1L);
                if (batch == null || batch.isEmpty()) {
                    break;
                }
                for (String line : batch) {
                    AsnOption option = parseAsnLine(line);
                    if (option == null) {
                        continue;
                    }
                    if (exactMatch != null && option.number() == exactMatch.number()) {
                        continue;
                    }
                    if (numericOnly && Long.toString(option.number()).startsWith(numericCandidate)) {
                        if (prefixMatches.size() < needed) {
                            prefixMatches.add(option);
                        }
                    } else if (option.organization().toLowerCase(Locale.ROOT).contains(lower)) {
                        if (orgMatches.size() < needed) {
                            orgMatches.add(option);
                        }
                    }
                }
                if (numericOnly && prefixMatches.size() >= needed) {
                    break;
                }
                if (!numericOnly && orgMatches.size() >= needed) {
                    break;
                }
                if (batch.size() < REDIS_SCAN_BATCH) {
                    break;
                }
                cursor += REDIS_SCAN_BATCH;
            }

            List<AsnOption> combined = new ArrayList<>(
                    (exactMatch == null ? 0 : 1) + prefixMatches.size() + orgMatches.size()
            );
            if (exactMatch != null) {
                combined.add(exactMatch);
            }
            combined.addAll(prefixMatches);
            combined.addAll(orgMatches);
            if (safeOffset >= combined.size()) {
                return List.of();
            }
            return combined.subList(safeOffset, Math.min(safeOffset + safeLimit, combined.size()));
        } catch (Exception exception) {
            log.warn("Redis ASN search failed for query '{}'", rawQuery, exception);
            return List.of();
        }
    }

    private List<AsnOption> searchAsnsInMemory(
            FallbackMemoryIndex mem,
            @Nullable String rawQuery,
            int safeOffset,
            int safeLimit
    ) {
        List<AsnOption> all = mem.asnOptions();
        if (all.isEmpty() || safeOffset >= all.size()) {
            return List.of();
        }
        if (rawQuery == null || rawQuery.isBlank()) {
            return all.subList(safeOffset, Math.min(safeOffset + safeLimit, all.size()));
        }
        String trimmed = rawQuery.trim();
        String numericCandidate = trimmed.regionMatches(true, 0, "AS", 0, 2)
                ? trimmed.substring(2).trim()
                : trimmed;
        boolean numericOnly = numericCandidate.matches("[0-9]{1,10}");
        Long exactNumber = null;
        AsnOption exactMatch = null;
        if (numericOnly) {
            try {
                exactNumber = Long.parseLong(numericCandidate);
                String exactOrg = mem.asnOrganizations().get(exactNumber);
                if (exactOrg != null) {
                    exactMatch = new AsnOption(exactNumber, exactOrg);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        int needed = safeOffset + safeLimit;
        List<AsnOption> prefixMatches = new ArrayList<>();
        List<AsnOption> orgMatches = new ArrayList<>();
        for (AsnOption option : all) {
            if (exactMatch != null && option.number() == exactMatch.number()) {
                continue;
            }
            if (numericOnly && Long.toString(option.number()).startsWith(numericCandidate)) {
                if (prefixMatches.size() < needed) {
                    prefixMatches.add(option);
                }
            } else if (option.organization().toLowerCase(Locale.ROOT).contains(lower)) {
                if (orgMatches.size() < needed) {
                    orgMatches.add(option);
                }
            }
        }
        List<AsnOption> combined = new ArrayList<>(
                (exactMatch == null ? 0 : 1) + prefixMatches.size() + orgMatches.size()
        );
        if (exactMatch != null) {
            combined.add(exactMatch);
        }
        combined.addAll(prefixMatches);
        combined.addAll(orgMatches);
        if (safeOffset >= combined.size()) {
            return List.of();
        }
        return combined.subList(safeOffset, Math.min(safeOffset + safeLimit, combined.size()));
    }

    public List<WorldCityOption> searchWorldCities(@Nullable String countryIso, @Nullable String rawQuery, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String normalizedCountry = countryIso == null || countryIso.isBlank()
                ? null
                : countryIso.trim().toUpperCase(Locale.ROOT);
        String query = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);

        List<WorldCityOption> pool = loadCountryCities(normalizedCountry);
        if (pool.isEmpty()) {
            return List.of();
        }
        if (query.isEmpty()) {
            return pool.subList(0, Math.min(safeLimit, pool.size()));
        }
        List<WorldCityOption> result = new ArrayList<>(safeLimit);
        for (WorldCityOption option : pool) {
            if (option.name().toLowerCase(Locale.ROOT).contains(query)
                    || Long.toString(option.id()).startsWith(query)) {
                result.add(option);
                if (result.size() >= safeLimit) {
                    break;
                }
            }
        }
        return result;
    }

    private List<WorldCityOption> loadCountryCities(@Nullable String normalizedCountry) {
        FallbackMemoryIndex mem = this.fallbackIndex;
        if (mem != null && !mem.worldCities().isEmpty()) {
            if (normalizedCountry != null) {
                return mem.worldCitiesByCountry().getOrDefault(normalizedCountry, List.of());
            }
            return mem.worldCities().values().stream()
                    .filter(entry -> !"CN".equals(entry.countryIso()))
                    .map(entry -> new WorldCityOption(entry.id(), entry.name(), entry.countryIso()))
                    .toList();
        }
        if (redisTemplate == null || normalizedCountry == null || "CN".equals(normalizedCountry)) {
            return List.of();
        }
        try {
            String key = RedisKeyConstant.GEOIP_CATALOG_WORLD_CITY_COUNTRY_PREFIX.getKey() + normalizedCountry;
            String raw = redisTemplate.opsForValue().get(key);
            if (raw == null || raw.isBlank()) {
                return List.of();
            }
            return objectMapper.readValue(raw, WORLD_CITY_LIST_TYPE);
        } catch (Exception exception) {
            log.warn("Redis world cities lookup failed for country {}", normalizedCountry, exception);
            return List.of();
        }
    }

    public List<String> searchIsps(@Nullable String rawQuery, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        List<String> geoCn = smallMeta.geoCnIsps();
        if (rawQuery == null || rawQuery.isBlank()) {
            return geoCn.subList(0, Math.min(safeLimit, geoCn.size()));
        }
        String lower = rawQuery.trim().toLowerCase(Locale.ROOT);
        Set<String> seen = new LinkedHashSet<>(safeLimit);
        for (String isp : geoCn) {
            if (isp.toLowerCase(Locale.ROOT).contains(lower)) {
                seen.add(isp);
                if (seen.size() >= safeLimit) {
                    return List.copyOf(seen);
                }
            }
        }

        FallbackMemoryIndex mem = this.fallbackIndex;
        if (mem != null && !mem.asnOptions().isEmpty()) {
            for (AsnOption asn : mem.asnOptions()) {
                String org = asn.organization();
                if (org.toLowerCase(Locale.ROOT).contains(lower)) {
                    seen.add(org);
                    if (seen.size() >= safeLimit) {
                        return List.copyOf(seen);
                    }
                }
            }
            return List.copyOf(seen);
        }

        if (redisTemplate == null) {
            return List.copyOf(seen);
        }
        try {
            String listKey = RedisKeyConstant.GEOIP_CATALOG_ASN_RANKED.getKey();
            long cursor = 0;
            while (seen.size() < safeLimit) {
                List<String> batch = redisTemplate.opsForList().range(listKey, cursor, cursor + REDIS_SCAN_BATCH - 1L);
                if (batch == null || batch.isEmpty()) {
                    break;
                }
                for (String line : batch) {
                    AsnOption option = parseAsnLine(line);
                    if (option != null && option.organization().toLowerCase(Locale.ROOT).contains(lower)) {
                        seen.add(option.organization());
                        if (seen.size() >= safeLimit) {
                            return List.copyOf(seen);
                        }
                    }
                }
                if (batch.size() < REDIS_SCAN_BATCH) {
                    break;
                }
                cursor += REDIS_SCAN_BATCH;
            }
        } catch (Exception exception) {
            log.warn("Redis ISP search failed for query '{}'", rawQuery, exception);
        }
        return List.copyOf(seen);
    }

    /**
     * Translates a normalized dashboard city key produced by {@code dashboard_ban_daily_geo}
     * or {@code HomeStatisticsMapper} into a human-readable city/country label.
     * Legacy rows that already store plain names are returned unchanged.
     */
    public String resolveDashboardCityLabel(@Nullable String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return "Unknown";
        }
        if (rawKey.startsWith(DASHBOARD_CITY_PREFIX)) {
            String rest = rawKey.substring(DASHBOARD_CITY_PREFIX.length());
            int sep = rest.indexOf(':');
            if (sep > 0 && sep + 1 < rest.length()) {
                String countryIso = rest.substring(0, sep).trim().toUpperCase(Locale.ROOT);
                String codePart = rest.substring(sep + 1).trim();
                try {
                    long code = Long.parseLong(codePart);
                    if ("CN".equals(countryIso)) {
                        CnDivision div = lookupCnDivision(code);
                        if (div != null) {
                            if (div.city() != null && !div.city().isBlank()) {
                                return div.city();
                            }
                            if (div.province() != null && !div.province().isBlank()) {
                                return div.province();
                            }
                            if (!div.fullName().isBlank()) {
                                return div.fullName();
                            }
                        }
                    } else {
                        IPDB.WorldCityEntry city = lookupWorldCity(code);
                        if (city != null && !city.name().isBlank()) {
                            return city.name();
                        }
                    }
                } catch (NumberFormatException ignored) {
                }
                String countryName = lookupCountryName(countryIso);
                return countryName != null ? countryName : countryIso;
            }
            return "Unknown";
        }
        if (rawKey.startsWith(DASHBOARD_COUNTRY_PREFIX)) {
            String countryIso = rawKey.substring(DASHBOARD_COUNTRY_PREFIX.length()).trim().toUpperCase(Locale.ROOT);
            String countryName = lookupCountryName(countryIso);
            return countryName != null ? countryName : (countryIso.isEmpty() ? "Unknown" : countryIso);
        }
        return rawKey;
    }

    @Nullable
    private static AsnOption parseAsnLine(@Nullable String line) {
        if (line == null) {
            return null;
        }
        int tab = line.indexOf('\t');
        if (tab <= 0 || tab + 1 >= line.length()) {
            return null;
        }
        try {
            long number = Long.parseLong(line.substring(0, tab));
            return new AsnOption(number, line.substring(tab + 1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @Nullable
    private static IPDB.WorldCityEntry parseWorldCityValue(long id, @Nullable String raw) {
        if (raw == null) {
            return null;
        }
        int tab = raw.indexOf('\t');
        if (tab <= 0 || tab + 1 >= raw.length()) {
            return null;
        }
        return new IPDB.WorldCityEntry(id, raw.substring(tab + 1), raw.substring(0, tab));
    }

    private record CnDivisionIndex(
            Map<Long, CnDivision> byCode,
            List<CnDivisionNode> tree,
            Map<Long, List<Long>> descendants
    ) {
    }

    private record RawDivisionRow(
            long id,
            long pid,
            int deep,
            String name,
            String pinyinPrefix,
            String pinyin,
            String extName
    ) {
    }

    private static CnDivisionIndex loadCnDivisionsFromClasspath() {
        InputStream stream = SparkleApplication.class.getResourceAsStream("/ok_data_level3.csv");
        if (stream == null) {
            log.warn("Division CSV /ok_data_level3.csv not found on classpath");
            return new CnDivisionIndex(Map.of(), List.of(), Map.of());
        }
        Map<Long, RawDivisionRow> rows = new TreeMap<>();
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            CsvReader<NamedCsvRecord> csv = CsvReader.builder().ofNamedCsvRecord(reader);
            for (NamedCsvRecord record : csv) {
                String idRaw = record.getField("id");
                String pidRaw = record.getField("pid");
                String deepRaw = record.getField("deep");
                String name = record.getField("name");
                String extName = record.getField("ext_name");
                if (idRaw == null || extName == null) {
                    continue;
                }
                try {
                    long id = Long.parseLong(idRaw.trim());
                    long pid = pidRaw == null || pidRaw.isBlank() ? 0L : Long.parseLong(pidRaw.trim());
                    int deep = deepRaw == null || deepRaw.isBlank() ? 0 : Integer.parseInt(deepRaw.trim());
                    String pinyin = record.getField("pinyin");
                    String pinyinPrefix = record.getField("pinyin_prefix");
                    rows.put(id, new RawDivisionRow(
                            id,
                            pid,
                            deep,
                            name == null ? extName : name.trim(),
                            pinyinPrefix == null ? "" : pinyinPrefix.trim(),
                            pinyin == null ? "" : pinyin.trim(),
                            extName.trim()
                    ));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (Exception exception) {
            log.error("Failed to load /ok_data_level3.csv", exception);
            return new CnDivisionIndex(Map.of(), List.of(), Map.of());
        }

        Map<Long, List<Long>> childrenByParent = new HashMap<>();
        List<Long> rootIds = new ArrayList<>();
        for (RawDivisionRow row : rows.values()) {
            if (row.pid() == 0L || !rows.containsKey(row.pid())) {
                rootIds.add(row.id());
            } else {
                childrenByParent.computeIfAbsent(row.pid(), ignored -> new ArrayList<>()).add(row.id());
            }
        }

        Map<Long, CnDivision> byCode = new HashMap<>(rows.size());
        for (RawDivisionRow row : rows.values()) {
            List<RawDivisionRow> chain = new ArrayList<>();
            RawDivisionRow cursor = row;
            int guard = 0;
            while (cursor != null && guard++ < 8) {
                chain.addFirst(cursor);
                cursor = cursor.pid() == 0L ? null : rows.get(cursor.pid());
            }
            String province = !chain.isEmpty() ? chain.get(0).extName() : null;
            String city = chain.size() >= 2 ? chain.get(1).extName() : null;
            String district = chain.size() >= 3 ? chain.get(2).extName() : null;
            StringJoiner fullName = new StringJoiner(" ");
            chain.forEach(item -> fullName.add(item.extName()));
            byCode.put(row.id(), new CnDivision(
                    row.id(),
                    row.pid(),
                    row.deep(),
                    row.name(),
                    row.extName(),
                    row.pinyin(),
                    row.pinyinPrefix(),
                    province,
                    city,
                    district,
                    fullName.toString()
            ));
        }

        Map<Long, List<Long>> descendants = new HashMap<>(rows.size());
        List<CnDivisionNode> tree = new ArrayList<>(rootIds.size());
        for (long rootId : rootIds) {
            tree.add(buildNode(rootId, byCode, childrenByParent, descendants));
        }
        return new CnDivisionIndex(Map.copyOf(byCode), List.copyOf(tree), Map.copyOf(descendants));
    }

    private static CnDivisionNode buildNode(
            long code,
            Map<Long, CnDivision> byCode,
            Map<Long, List<Long>> childrenByParent,
            Map<Long, List<Long>> descendants
    ) {
        CnDivision div = byCode.get(code);
        List<Long> childIds = childrenByParent.getOrDefault(code, List.of());
        List<CnDivisionNode> childNodes = new ArrayList<>(childIds.size());
        List<Long> allCodes = new ArrayList<>();
        allCodes.add(code);
        for (long childId : childIds) {
            CnDivisionNode childNode = buildNode(childId, byCode, childrenByParent, descendants);
            childNodes.add(childNode);
            allCodes.addAll(descendants.getOrDefault(childId, List.of()));
        }
        descendants.put(code, List.copyOf(allCodes));
        return new CnDivisionNode(
                code,
                div.extName(),
                div.fullName(),
                div.pinyin(),
                List.copyOf(childNodes)
        );
    }
}
