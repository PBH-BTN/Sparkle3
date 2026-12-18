package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.SparkleApplication;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import com.ghostchu.btn.sparkle.util.ipdb.IPDB;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import de.siegmar.fastcsv.reader.CsvReader;
import de.siegmar.fastcsv.reader.NamedCsvRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * In-memory catalog built from the bundled China administrative division CSV and the loaded
 * MaxMind GeoLite2 + GeoCN databases. Powers runtime hydration of compact {@code peer_geoip}
 * records and structured filter dropdowns.
 */
@Slf4j
@Service
public class GeoIpCatalogService {
    public static final String TASK_ID = "geoip-catalog-index-startup";
    public static final String DASHBOARD_CITY_PREFIX = "__geo__:";
    public static final String DASHBOARD_COUNTRY_PREFIX = "__geo_country__:";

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

    record MmdbCatalogSnapshot(
            Map<String, String> countryNames,
            List<CountryOption> countries,
            Map<Long, IPDB.WorldCityEntry> worldCities,
            Map<String, List<WorldCityOption>> worldCitiesByCountry,
            Map<Long, String> asnOrganizations,
            List<AsnOption> asnOptions,
            List<String> geoCnIsps,
            List<String> geoCnNetTypes
    ) {
        static MmdbCatalogSnapshot empty() {
            return new MmdbCatalogSnapshot(
                    Map.of(), List.of(), Map.of(), Map.of(),
                    Map.of(), List.of(), List.of(), List.of()
            );
        }
    }

    private static final CnDivisionIndex SHARED_CN_INDEX = loadCnDivisionsFromClasspath();

    private final Map<Long, CnDivision> cnDivisions;
    private final List<CnDivisionNode> cnDivisionTree;
    private final Map<Long, List<Long>> cnDivisionDescendants;
    private volatile MmdbCatalogSnapshot mmdbCatalog = MmdbCatalogSnapshot.empty();
    private volatile boolean ready = false;

    @Autowired
    public GeoIpCatalogService(IPDBManager ipdbManager, TaskStatusService tasks) {
        this.cnDivisions = SHARED_CN_INDEX.byCode();
        this.cnDivisionTree = SHARED_CN_INDEX.tree();
        this.cnDivisionDescendants = SHARED_CN_INDEX.descendants();

        tasks.ensure(TaskDefinition.startup(
                TASK_ID,
                TaskGroup.STARTUP,
                "admin.tasks.items.geoip-catalog-index-startup.name",
                "admin.tasks.items.geoip-catalog-index-startup.description"
        ));
        Thread.ofVirtual().name("geoip-catalog-index").start(() -> buildMmdbCatalog(ipdbManager, tasks));
    }

    /** Constructor for tests with explicit in-memory catalog data. */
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
        this.mmdbCatalog = compileSnapshot(countryNames, worldCities, asnOrganizations, geoCnIsps, geoCnNetTypes);
        this.ready = true;
    }

    public boolean isReady() {
        return ready;
    }

    public static List<Long> expandStaticCnDivisionCodes(long code) {
        return SHARED_CN_INDEX.descendants().getOrDefault(code, List.of());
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
            long totalStartMs = System.currentTimeMillis();
            Map<String, String> countries = new HashMap<>();
            Map<Long, IPDB.WorldCityEntry> cities = new HashMap<>();
            Map<Long, String> asns = new HashMap<>();
            Set<String> isps = new TreeSet<>();
            Set<String> netTypes = new TreeSet<>();
            Exception firstError = null;

            // 1. GeoCN first (smallest database; makes ISP & netType available within milliseconds)
            try {
                long stepStart = System.currentTimeMillis();
                ipdb.collectGeoCnCatalogValues(isps, netTypes);
                this.mmdbCatalog = compileSnapshot(countries, cities, asns, isps, netTypes);
                log.info("GeoCN catalog indexed in {} ms: {} ISPs, {} netTypes",
                        System.currentTimeMillis() - stepStart, isps.size(), netTypes.size());
            } catch (Exception exception) {
                log.error("Unable to index GeoCN catalog", exception);
                firstError = exception;
            }

            // 2. GeoLite2-ASN second (makes ASN and searchable ISP options available quickly)
            try {
                long stepStart = System.currentTimeMillis();
                ipdb.collectAsnCatalog(asns);
                this.mmdbCatalog = compileSnapshot(countries, cities, asns, isps, netTypes);
                log.info("GeoLite2-ASN catalog indexed in {} ms: {} ASNs",
                        System.currentTimeMillis() - stepStart, asns.size());
            } catch (Exception exception) {
                log.error("Unable to index GeoLite2-ASN catalog", exception);
                if (firstError == null) {
                    firstError = exception;
                }
            }

            // 3. GeoLite2-City last (largest database; populates countries and world cities)
            try {
                long stepStart = System.currentTimeMillis();
                ipdb.collectWorldCityCatalog(countries, cities);
                this.mmdbCatalog = compileSnapshot(countries, cities, asns, isps, netTypes);
                log.info("GeoLite2-City catalog indexed in {} ms: {} countries, {} world cities",
                        System.currentTimeMillis() - stepStart, countries.size(), cities.size());
            } catch (Exception exception) {
                log.error("Unable to index GeoLite2-City catalog", exception);
                if (firstError == null) {
                    firstError = exception;
                }
            }

            log.info(
                    "GeoIP catalog finished in {} ms: {} countries, {} world cities, {} ASNs, {} GeoCN ISPs, {} netTypes",
                    System.currentTimeMillis() - totalStartMs,
                    countries.size(), cities.size(), asns.size(), isps.size(), netTypes.size()
            );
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

    private static MmdbCatalogSnapshot compileSnapshot(
            Map<String, String> rawCountries,
            Map<Long, IPDB.WorldCityEntry> rawCities,
            Map<Long, String> rawAsns,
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
                .sorted(Comparator.comparingLong(AsnOption::number))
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

        return new MmdbCatalogSnapshot(
                Map.copyOf(countryNames),
                countryOptions,
                worldCities,
                Map.copyOf(citiesByCountry),
                asnMap,
                asnOptions,
                geoCnIsps,
                geoCnNetTypes
        );
    }

    @Nullable
    public CnDivision lookupCnDivision(long code) {
        return cnDivisions.get(code);
    }

    /**
     * Expands a China administrative division code into itself plus all descendant codes.
     * Returns an empty list if {@code code} is not present in the China division table.
     */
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
        String name = mmdbCatalog.countryNames().get(normalized);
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
        return mmdbCatalog.worldCities().get(geoNameId);
    }

    @Nullable
    public String lookupAsnOrganization(long asn) {
        return mmdbCatalog.asnOrganizations().get(asn);
    }

    public List<CountryOption> getCountries() {
        return mmdbCatalog.countries();
    }

    public List<String> getPrefilledIsps() {
        return mmdbCatalog.geoCnIsps();
    }

    public List<String> getPrefilledNetTypes() {
        return mmdbCatalog.geoCnNetTypes();
    }

    public List<AsnOption> searchAsns(@Nullable String rawQuery, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        List<AsnOption> all = mmdbCatalog.asnOptions();
        if (all.isEmpty()) {
            return List.of();
        }
        if (rawQuery == null || rawQuery.isBlank()) {
            return all.subList(0, Math.min(safeLimit, all.size()));
        }
        String trimmed = rawQuery.trim();
        String numericCandidate = trimmed.regionMatches(true, 0, "AS", 0, 2)
                ? trimmed.substring(2).trim()
                : trimmed;
        String lower = trimmed.toLowerCase(Locale.ROOT);
        List<AsnOption> exactOrPrefix = new ArrayList<>();
        List<AsnOption> contains = new ArrayList<>();
        for (AsnOption option : all) {
            String numStr = Long.toString(option.number());
            if (!numericCandidate.isEmpty() && numStr.equals(numericCandidate)) {
                exactOrPrefix.addFirst(option);
            } else if (!numericCandidate.isEmpty() && numStr.startsWith(numericCandidate)) {
                exactOrPrefix.add(option);
            } else if (option.organization().toLowerCase(Locale.ROOT).contains(lower)) {
                contains.add(option);
            }
            if (exactOrPrefix.size() + contains.size() >= safeLimit * 3) {
                break;
            }
        }
        List<AsnOption> result = new ArrayList<>(Math.min(safeLimit, exactOrPrefix.size() + contains.size()));
        for (AsnOption option : exactOrPrefix) {
            if (result.size() >= safeLimit) {
                return result;
            }
            result.add(option);
        }
        for (AsnOption option : contains) {
            if (result.size() >= safeLimit) {
                return result;
            }
            result.add(option);
        }
        return result;
    }

    public List<WorldCityOption> searchWorldCities(@Nullable String countryIso, @Nullable String rawQuery, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String normalizedCountry = countryIso == null || countryIso.isBlank()
                ? null
                : countryIso.trim().toUpperCase(Locale.ROOT);
        String query = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);

        List<WorldCityOption> pool;
        if (normalizedCountry != null) {
            pool = mmdbCatalog.worldCitiesByCountry().getOrDefault(normalizedCountry, List.of());
        } else {
            pool = mmdbCatalog.worldCities().values().stream()
                    .filter(entry -> !"CN".equals(entry.countryIso()))
                    .map(entry -> new WorldCityOption(entry.id(), entry.name(), entry.countryIso()))
                    .toList();
        }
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

    public List<String> searchIsps(@Nullable String rawQuery, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        MmdbCatalogSnapshot snapshot = this.mmdbCatalog;
        if (rawQuery == null || rawQuery.isBlank()) {
            List<String> geoCn = snapshot.geoCnIsps();
            return geoCn.subList(0, Math.min(safeLimit, geoCn.size()));
        }
        String lower = rawQuery.trim().toLowerCase(Locale.ROOT);
        Set<String> seen = new LinkedHashSet<>(safeLimit);
        for (String isp : snapshot.geoCnIsps()) {
            if (isp.toLowerCase(Locale.ROOT).contains(lower)) {
                seen.add(isp);
                if (seen.size() >= safeLimit) {
                    return List.copyOf(seen);
                }
            }
        }
        for (AsnOption asn : snapshot.asnOptions()) {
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
