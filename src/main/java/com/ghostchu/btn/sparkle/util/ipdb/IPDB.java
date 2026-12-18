package com.ghostchu.btn.sparkle.util.ipdb;

import com.ghostchu.btn.sparkle.SparkleApplication;
import com.ghostchu.btn.sparkle.util.ipdb.geocn.GeoCN1;
import com.ghostchu.btn.sparkle.util.ipdb.geocn.GeoCN2;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.maxmind.db.*;
import com.maxmind.db.Reader;
import com.maxmind.geoip2.DatabaseReader;
import com.maxmind.geoip2.model.AsnResponse;
import com.maxmind.geoip2.model.CityResponse;
import com.maxmind.geoip2.model.CountryResponse;
import com.maxmind.geoip2.record.City;
import com.maxmind.geoip2.record.Country;
import io.sentry.Sentry;
import lombok.Cleanup;
import lombok.Getter;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.Okio;
import org.jetbrains.annotations.NotNull;
import org.tukaani.xz.XZInputStream;

import java.io.*;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;


@Slf4j
public final class IPDB implements AutoCloseable {
    private final File mmdbCityFile;
    private final File mmdbASNFile;
    private final boolean autoUpdate;
    private final File mmdbGeoCNFile;
    private final OkHttpClient httpClient;
    @Getter
    private DatabaseReader mmdbCity;
    @Getter
    private DatabaseReader mmdbASN;
    private List<String> languageTag;
    private GeoCN2 geoCN2;
    private GeoCN1 geoCN1;

    public IPDB(File dataFolder, String accountId, String licenseKey, String databaseCity, String databaseASN, String databaseGeoCN, boolean autoUpdate, String userAgent) throws IllegalArgumentException, IOException {
//        this.dataFolder = dataFolder;
//        this.accountId = accountId;
//        this.licenseKey = licenseKey;
        File directory = new File(dataFolder, "geoip");
        directory.mkdirs();
        this.mmdbCityFile = new File(directory, "GeoIP-City.mmdb");
        this.mmdbASNFile = new File(directory, "GeoIP-ASN.mmdb");
        this.mmdbGeoCNFile = new File(directory, "GeoCN.mmdb");
        this.autoUpdate = autoUpdate;
//        this.userAgent = userAgent;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(15))
                .readTimeout(Duration.ofMinutes(3))
                .callTimeout(Duration.ofMinutes(3))
                .followRedirects(true)
                .authenticator((route, response) -> {
                    if (response.request().header("Authorization") != null) {
                        return null; // 已经尝试过认证，不再重试
                    }
                    String credential = Credentials.basic(accountId, licenseKey);
                    return response.request().newBuilder().header("Authorization", credential).build();
                })
                .build();
        if (needUpdateMMDB(mmdbCityFile)) {
            updateMMDB(databaseCity, mmdbCityFile);
        }
        if (needUpdateMMDB(mmdbASNFile)) {
            updateMMDB(databaseASN, mmdbASNFile);
        }
        if (needUpdateMMDB(mmdbGeoCNFile)) {
            updateMMDB(databaseGeoCN, mmdbGeoCNFile);
        }
        loadMMDB();
    }

    public IPGeoData query(InetAddress address) {
        IPGeoData geoData = new IPGeoData();
        try {
            geoData.setAs(queryAS(address));
        } catch (Exception e) {
            log.debug("Unable to query AS", e);
        }
        try {
            geoData.setCountry(queryCountry(address));
        } catch (Exception e) {
            log.debug("Unable to query Country", e);
        }
        try {
            geoData.setCity(queryCity(address));
        } catch (Exception e) {
            log.debug("Unable to query City", e);
        }
        try {
            geoData.setNetwork(queryNetwork(address));
        } catch (Exception e) {
            log.debug("Unable to query Network", e);
        }
        if (geoData.getCountry() != null && geoData.getCountry().getIso() != null) {
            String iso = geoData.getCountry().getIso();
            if ("CN".equalsIgnoreCase(iso) || "TW".equalsIgnoreCase(iso)
                    || "HK".equalsIgnoreCase(iso) || "MO".equalsIgnoreCase(iso)) {
                queryGeoCN(address, geoData);
            }
        }
        return geoData;
    }

    private void queryGeoCN(InetAddress address, IPGeoData geoData) {
        try {
            var data = geoCN2.query(address);
            if (data != null) {
                geoData.mergeFrom(data, true);
            }
        } catch (IllegalStateException e) {
            try {
                var data = geoCN1.query(address);
                if (data != null) {
                    geoData.mergeFrom(data, true);
                }
            } catch (IOException ioe1) {
                log.debug("Unable to query GeoCN", ioe1);
            }
        } catch (IOException ioe) {
            log.debug("Unable to query GeoCN", ioe);
        }
    }

    public void forEachChineseCityNetwork(Consumer<GeoNetworkRecord> consumer) throws IOException {
        if (geoCN2 != null) {
            try {
                geoCN2.forEachNetwork(consumer);
                return;
            } catch (IllegalStateException exception) {
                log.debug("GeoCN database uses revision 1, falling back to legacy reader");
            }
        }
        if (geoCN1 != null) {
            geoCN1.forEachNetwork(consumer);
            return;
        }
        throw new IOException("GeoCN database is not available");
    }

    @SuppressWarnings("unchecked")
    public void forEachWorldCityNetwork(Consumer<GeoNetworkRecord> consumer) throws IOException {
        try (Reader reader = new Reader(
                mmdbCityFile,
                Reader.FileMode.MEMORY_MAPPED,
                new MaxMindNodeCache()
        )) {
            try {
                var networks = reader.networks(Map.class);
                while (networks.hasNext()) {
                    var record = networks.next();
                    Map<String, Object> data = record.data();
                    if (data == null) {
                        continue;
                    }
                    Map<String, Object> country = asMap(data.get("country"));
                    if (country.isEmpty()) {
                        country = asMap(data.get("registered_country"));
                    }
                    String countryIso = stringValue(country.get("iso_code"));
                    Set<String> provinceNames = new LinkedHashSet<>();
                    Object subdivisions = data.get("subdivisions");
                    if (subdivisions instanceof Collection<?> collection) {
                        for (Object subdivision : collection) {
                            provinceNames.addAll(collectNames(asMap(subdivision).get("names")));
                        }
                    }
                    Set<String> cityNames = new LinkedHashSet<>(
                            collectNames(asMap(data.get("city")).get("names"))
                    );
                    consumer.accept(new GeoNetworkRecord(
                            record.network(),
                            countryIso,
                            Set.copyOf(provinceNames),
                            Set.copyOf(cityNames)
                    ));
                }
            } catch (InvalidNetworkException exception) {
                throw new IOException("Unable to enumerate GeoIP city networks", exception);
            }
        }
    }

    public record WorldCityEntry(long id, String name, String countryIso) {
    }

    public String catalogFingerprint() {
        return "city:" + fileFingerprint(mmdbCityFile)
                + "|asn:" + fileFingerprint(mmdbASNFile)
                + "|geocn:" + fileFingerprint(mmdbGeoCNFile);
    }

    private static String fileFingerprint(File file) {
        if (file == null || !file.exists()) {
            return "missing";
        }
        return file.length() + ":" + file.lastModified();
    }

    public static final class GeoCnCatalogRow {
        private final String isp;
        private final String type;
        private final String net;

        @MaxMindDbConstructor
        public GeoCnCatalogRow(
                @MaxMindDbParameter(name = "isp") String isp,
                @MaxMindDbParameter(name = "type") String type,
                @MaxMindDbParameter(name = "net") String net
        ) {
            this.isp = isp;
            this.type = type;
            this.net = net;
        }
    }

    public static final class AsnCatalogRow {
        private final Long number;
        private final String organization;

        @MaxMindDbConstructor
        public AsnCatalogRow(
                @MaxMindDbParameter(name = "autonomous_system_number") Long number,
                @MaxMindDbParameter(name = "autonomous_system_organization") String organization
        ) {
            this.number = number;
            this.organization = organization;
        }
    }

    public static final class NamedGeoCatalogRow {
        private final String isoCode;
        private final Long geoNameId;
        private final Map<String, String> names;

        @MaxMindDbConstructor
        public NamedGeoCatalogRow(
                @MaxMindDbParameter(name = "iso_code") String isoCode,
                @MaxMindDbParameter(name = "geoname_id") Long geoNameId,
                @MaxMindDbParameter(name = "names") Map<String, String> names
        ) {
            this.isoCode = isoCode;
            this.geoNameId = geoNameId;
            this.names = names;
        }
    }

    public static final class WorldCityCatalogRow {
        private final NamedGeoCatalogRow country;
        private final NamedGeoCatalogRow registeredCountry;
        private final NamedGeoCatalogRow city;

        @MaxMindDbConstructor
        public WorldCityCatalogRow(
                @MaxMindDbParameter(name = "country") NamedGeoCatalogRow country,
                @MaxMindDbParameter(name = "registered_country") NamedGeoCatalogRow registeredCountry,
                @MaxMindDbParameter(name = "city") NamedGeoCatalogRow city
        ) {
            this.country = country;
            this.registeredCountry = registeredCountry;
            this.city = city;
        }
    }

    public void collectGeoCnCatalogValues(Set<String> isps, Set<String> netTypes) throws IOException {
        if (mmdbGeoCNFile == null || !mmdbGeoCNFile.exists()) {
            log.warn("GeoCN MMDB file does not exist: {}", mmdbGeoCNFile);
            return;
        }
        try (Reader reader = new Reader(
                mmdbGeoCNFile,
                Reader.FileMode.MEMORY_MAPPED,
                NoCache.getInstance()
        )) {
            var networks = reader.networks(GeoCnCatalogRow.class);
            while (networks.hasNext()) {
                var row = networks.next().data();
                if (row == null) {
                    continue;
                }
                if (row.isp != null && !row.isp.isBlank()) {
                    isps.add(row.isp.trim());
                }
                String netType = row.type != null && !row.type.isBlank() ? row.type : row.net;
                if (netType != null && !netType.isBlank()) {
                    netTypes.add(netType.trim());
                }
            }
        } catch (InvalidNetworkException exception) {
            throw new IOException("Unable to enumerate GeoCN catalog values", exception);
        }
    }

    public void collectWorldCityCatalog(
            Map<String, String> countryNames,
            Map<Long, WorldCityEntry> cities
    ) throws IOException {
        if (mmdbCityFile == null || !mmdbCityFile.exists()) {
            log.warn("GeoIP City MMDB file does not exist: {}", mmdbCityFile);
            return;
        }
        try (Reader reader = new Reader(
                mmdbCityFile,
                Reader.FileMode.MEMORY_MAPPED,
                NoCache.getInstance()
        )) {
            var networks = reader.networks(WorldCityCatalogRow.class);
            while (networks.hasNext()) {
                var row = networks.next().data();
                if (row == null) {
                    continue;
                }
                NamedGeoCatalogRow country = row.country != null && row.country.isoCode != null
                        ? row.country
                        : row.registeredCountry;
                if (country == null || country.isoCode == null || country.isoCode.isBlank()) {
                    continue;
                }
                String normalizedIso = country.isoCode.trim().toUpperCase(Locale.ROOT);
                if (!countryNames.containsKey(normalizedIso)) {
                    String countryName = pickLocalizedName(country.names);
                    if (countryName != null) {
                        countryNames.put(normalizedIso, countryName);
                    }
                }
                NamedGeoCatalogRow city = row.city;
                if (city != null && city.geoNameId != null && city.geoNameId > 0L
                        && !cities.containsKey(city.geoNameId)) {
                    String cityName = pickLocalizedName(city.names);
                    if (cityName != null) {
                        cities.put(city.geoNameId, new WorldCityEntry(city.geoNameId, cityName, normalizedIso));
                    }
                }
            }
        } catch (InvalidNetworkException exception) {
            throw new IOException("Unable to enumerate GeoIP city catalog", exception);
        }
    }

    public void collectAsnCatalog(Map<Long, String> asnOrganizations) throws IOException {
        collectAsnCatalog(asnOrganizations, null);
    }

    public void collectAsnCatalog(
            Map<Long, String> asnOrganizations,
            Map<Long, Integer> asnNetworkCounts
    ) throws IOException {
        if (mmdbASNFile == null || !mmdbASNFile.exists()) {
            log.warn("GeoIP ASN MMDB file does not exist: {}", mmdbASNFile);
            return;
        }
        try (Reader reader = new Reader(
                mmdbASNFile,
                Reader.FileMode.MEMORY_MAPPED,
                NoCache.getInstance()
        )) {
            var networks = reader.networks(AsnCatalogRow.class);
            while (networks.hasNext()) {
                var row = networks.next().data();
                if (row == null) {
                    continue;
                }
                if (row.number != null && row.number > 0L
                        && row.organization != null && !row.organization.isBlank()) {
                    asnOrganizations.putIfAbsent(row.number, row.organization.trim());
                    if (asnNetworkCounts != null) {
                        asnNetworkCounts.merge(row.number, 1, Integer::sum);
                    }
                }
            }
        } catch (InvalidNetworkException exception) {
            throw new IOException("Unable to enumerate GeoIP ASN catalog", exception);
        }
    }

    private String pickLocalizedName(Object value) {
        if (!(value instanceof Map<?, ?> names)) {
            return null;
        }
        for (String key : List.of("zh-CN", "en")) {
            Object candidate = names.get(key);
            String text = stringValue(candidate);
            if (text != null && !text.isBlank()) {
                return text.trim();
            }
        }
        for (Object candidate : names.values()) {
            String text = stringValue(candidate);
            if (text != null && !text.isBlank()) {
                return text.trim();
            }
        }
        return null;
    }

    private Long longValue(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, item) -> result.put(String.valueOf(key), item));
        return result;
    }

    private Set<String> collectNames(Object value) {
        if (!(value instanceof Map<?, ?> names)) {
            return Set.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (Object name : names.values()) {
            String text = stringValue(name);
            if (text != null && !text.isBlank()) {
                result.add(text);
            }
        }
        return Set.copyOf(result);
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private IPGeoData.NetworkData queryNetwork(InetAddress address) {
        if (mmdbASN == null) {
            return null;
        }
        try {
            IPGeoData.NetworkData networkData = new IPGeoData.NetworkData();
            AsnResponse asnResponse = mmdbASN.asn(address);
            networkData.setIsp(asnResponse.getAutonomousSystemOrganization());
            networkData.setNetType(null);
            return networkData;
        } catch (Exception e) {
            log.debug("Unable to query Network", e);
            return null;
        }
    }


    private IPGeoData.CityData queryCity(InetAddress address) {
        if (mmdbCity == null) {
            return null;
        }
        try {
            IPGeoData.CityData cityData = new IPGeoData.CityData();
            //IPGeoData.CityData.LocationData locationData = new IPGeoData.CityData.LocationData();
            CityResponse cityResponse = mmdbCity.city(address);
            City city = cityResponse.getCity();
//            Location location = cityResponse.location();
            cityData.setName(city.getName());
            cityData.setIso(city.getGeoNameId());
            cityData.setMaxmindGeoNameId(city.getGeoNameId());
            if (!cityResponse.getSubdivisions().isEmpty()) {
                cityData.setSubdivisionIso(cityResponse.getSubdivisions().getFirst().getIsoCode());
            }
//            locationData.setTimeZone(location.timeZone());
//            locationData.setLongitude(location.longitude());
//            locationData.setLatitude(location.latitude());
//            locationData.setAccuracyRadius(location.accuracyRadius());
//            cityData.setLocation(locationData);
            return cityData;
        } catch (Exception e) {
            log.debug("Unable to query City", e);
            return null;
        }
    }

    private IPGeoData.CountryData queryCountry(InetAddress address) {
        if (mmdbCity == null) {
            return null;
        }
        try {
            IPGeoData.CountryData countryData = new IPGeoData.CountryData();
            CountryResponse countryResponse = mmdbCity.country(address);
            Country country = countryResponse.getCountry();
            countryData.setIso(country.getIsoCode());
            String countryRegionName = country.getName();
            // 对 TW,HK,MO 后处理，偷个懒
            var code = languageTag.getFirst();
            code = code.toLowerCase(Locale.ROOT).replace("-", "_");
            // 台湾、香港、澳门地区有一个独立 ISO 代码，需要手动处理一下保证符合所在地法律法规
            // 这坨代码已经改成一坨了，有时间得写个好点的 :(
            if (("zh_cn".equals(code) || "zh_hk".equals(code) || "zh_mo".equals(code)) && ("TW".equals(country.getIsoCode()) || "HK".equals(country.getIsoCode()) || "MO".equalsIgnoreCase(country.getIsoCode()))) {
                countryRegionName = "中国" + countryRegionName;
            }
            countryData.setName(countryRegionName);
            return countryData;
        } catch (Exception e) {
            log.debug("Unable to query Country", e);
            return null;
        }
    }


    private IPGeoData.ASData queryAS(InetAddress address) {
        if (mmdbASN == null) {
            return null;
        }
        try {
            IPGeoData.ASData asData = new IPGeoData.ASData();
            AsnResponse asnResponse = mmdbASN.asn(address);
            IPGeoData.ASData.ASNetwork network = new IPGeoData.ASData.ASNetwork();
            network.setPrefixLength(asnResponse.network().prefixLength());
            network.setIpAddress(asnResponse.network().networkAddress().getHostAddress());
            asData.setNumber(asnResponse.getAutonomousSystemNumber());
            asData.setOrganization(asnResponse.getAutonomousSystemOrganization());
            asData.setIpAddress(asnResponse.getIpAddress());
            asData.setNetwork(network);
            return asData;
        } catch (Exception e) {
            log.debug("Unable to query AS", e);
            return null;
        }
    }

    private void loadMMDB() throws IOException {
        this.languageTag = List.of("en");
        try {
            this.mmdbCity = new DatabaseReader.Builder(mmdbCityFile)
                    .locales(List.of("zh-CN", "en"))
                    .fileMode(Reader.FileMode.MEMORY_MAPPED)
                    .withCache(new MaxMindNodeCache())
                    .build();
        } catch (InvalidDatabaseException exception) {
            mmdbCityFile.delete();
            mmdbCityFile.deleteOnExit();
            log.error("Unable to load GeoIP City database, the file may be corrupted. It has been deleted and will be re-downloaded on next startup.", exception);
        }
        try {
            this.mmdbASN = new DatabaseReader.Builder(mmdbASNFile)
                    .locales(List.of("zh-CN", "en"))
                    .fileMode(Reader.FileMode.MEMORY_MAPPED)
                    .withCache(new MaxMindNodeCache())
                    .build();
        } catch (InvalidDatabaseException exception) {
            mmdbASNFile.delete();
            mmdbASNFile.deleteOnExit();
            log.error("Unable to load GeoIP ASN database, the file may be corrupted. It has been deleted and will be re-downloaded on next startup.", exception);
        }
        try {
            @Cleanup
            var divisionReader = new InputStreamReader(SparkleApplication.class.getResourceAsStream("/ok_data_level3.csv"));
            this.geoCN2 = new GeoCN2(mmdbGeoCNFile, divisionReader, new MaxMindNodeCache());
        } catch (InvalidDatabaseException exception) {
            mmdbGeoCNFile.delete();
            mmdbGeoCNFile.deleteOnExit();
            log.error("Unable to load GeoCN database (version 2), the file may be corrupted. It has been deleted and will be re-downloaded on next startup.", exception);
        }
        try {
            this.geoCN1 = new GeoCN1(mmdbGeoCNFile, new MaxMindNodeCache());
        } catch (InvalidDatabaseException exception) {
            mmdbGeoCNFile.delete();
            mmdbGeoCNFile.deleteOnExit();
            log.error("Unable to load GeoCN database (version 1), the file may be corrupted. It has been deleted and will be re-downloaded on next startup.", exception);
        }
    }

    private void updateMMDB(String databaseName, File target) throws IOException {
        log.info("UPDATING IPDB DATA FOR DATABASE " + databaseName);
        IPDBDownloadSource mirror1 = new IPDBDownloadSource("https://github.com/PBH-BTN/GeoLite.mmdb/releases/latest/download/", databaseName, true);
        IPDBDownloadSource mirror3 = new IPDBDownloadSource("https://pbh-static.paulzzh.com/ipdb/", databaseName, true);
        IPDBDownloadSource mirror4 = new IPDBDownloadSource("https://pbh-static.ghostchu.com/ipdb/", databaseName, true);
        Path tmp = Files.createTempFile(databaseName, ".mmdb");
        downloadFile(tmp, databaseName, mirror1, mirror3, mirror4).join();
        if (!tmp.toFile().exists()) {
            if (isMmdbNeverDownloaded(target)) {
                throw new IllegalStateException("Download mmdb database failed!");
            } else {
                log.warn("MMDB database exists but update failed: {}", databaseName);
            }
        }
        Files.move(tmp, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }


    private boolean isMmdbNeverDownloaded(File target) {
        return !target.exists();
    }

    private boolean needUpdateMMDB(File target) {
        if (!target.exists()) {
            return true;
        }
        if (!autoUpdate) {
            return false;
        }
        // 45天
        long updateInterval = 3888000000L;
        return System.currentTimeMillis() - target.lastModified() > updateInterval;
    }

    private CompletableFuture<Void> downloadFile(Path path, String databaseName, IPDBDownloadSource... mirrorList) {
        return downloadFile(Arrays.stream(mirrorList).collect(Collectors.toList()), path, databaseName);
    }

    private CompletableFuture<Void> downloadFile(List<IPDBDownloadSource> mirrorList, Path path, String databaseName) {
        return CompletableFuture.runAsync(() -> {
            IPDBDownloadSource mirror = mirrorList.removeFirst();
            // 创建带有进度追踪器的 HTTP 客户端
            Request request = new Request.Builder()
                    .url(mirror.getIPDBUrl())
                    .get()
                    .build();
            try (Response response = httpClient.newCall(request).execute()) {
                var body = response.body();
                long totalSize = body.contentLength();
                long totalRead = 0;
                if (response.code() == 200) {
                    if (mirror.supportXzip()) {
                        try {
                            File tmp = File.createTempFile(databaseName, ".tmp");
                            try (XZInputStream gzipInputStream = new XZInputStream(body.byteStream());
                                 FileOutputStream fileOutputStream = new FileOutputStream(tmp)) {
                                byte[] buffer = new byte[1024];
                                int len;
                                while ((len = gzipInputStream.read(buffer)) > 0) {
                                    totalRead += len;
                                    fileOutputStream.write(buffer, 0, len);
                                }
                            }
                            // validate mmdb
                            validateMMDB(tmp);
                            Files.move(tmp.toPath(), path, StandardCopyOption.REPLACE_EXISTING);
                            log.info("IPDB update {} success", databaseName);
                            return;
                        } catch (IOException e) {
                            log.warn("IPDB update {} failed: unable to unzip the archive", databaseName, e);
                        }
                    } else {
                        // 直接保存文件
                        try (var source = body.source();
                             var sink = Okio.buffer(Okio.sink(path))) {
                            sink.writeAll(source);
                            log.info("IPDB update {} success", databaseName);
                            return;
                        }
                    }
                }

                if (!mirrorList.isEmpty()) {
                    log.warn("Retry IPDB update from backup source....");
                    downloadFile(mirrorList, path, databaseName).join();
                    return;
                }
                log.error("IPDB update {} failed: {} - {}", databaseName, response.code(), response.body().string());
            } catch (Exception e) {
                if (!mirrorList.isEmpty()) {
                    log.warn("Retry IPDB update from backup source....");
                    downloadFile(mirrorList, path, databaseName).join();
                    return;
                }
                log.error("IPDB update {} failed: {}", databaseName, e.getMessage(), e);
            }
        });
    }

    private void validateMMDB(File tmp) throws IOException {
        try (InputStream is = new FileInputStream(tmp);
             var reader = new Reader(is, NoCache.getInstance())) {
            log.debug("Validate mmdb {} success: {}", tmp.getName(), reader.getMetadata());
        }
    }

    @Override
    public void close() {
        if (this.mmdbCity != null) {
            try {
                this.mmdbCity.close();
            } catch (IOException ignored) {

            }
        }
        if (this.mmdbASN != null) {
            try {
                this.mmdbASN.close();
            } catch (IOException ignored) {

            }
        }
        if (this.geoCN2 != null) {
            try {
                this.geoCN2.close();
            } catch (Exception ignored) {

            }
        }
        if (this.geoCN1 != null) {
            try {
                this.geoCN1.close();
            } catch (Exception ignored) {

            }
        }
    }


    public static final class MaxMindNodeCache implements NodeCache {
        private final Cache<@NotNull CacheKey, @NotNull DecodedValue> cache = CacheBuilder.newBuilder()
                .maximumSize(2000)
                .expireAfterAccess(Duration.ofHours(1))
                .build();

        @SneakyThrows
        @Override
        public DecodedValue get(CacheKey cacheKey, Loader loader) {
            return cache.get(cacheKey, () -> loader.load(cacheKey));
        }
    }

}
