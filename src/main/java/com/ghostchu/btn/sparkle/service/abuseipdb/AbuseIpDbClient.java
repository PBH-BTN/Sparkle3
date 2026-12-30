package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class AbuseIpDbClient {
    public static final String DEFAULT_BASE_URL = "https://api.abuseipdb.com";
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final int MAX_STORED_REPORTS = 100;
    private static final Duration RATE_LIMIT_CACHE_TTL = Duration.ofHours(24);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final @Nullable RedisTemplate<String, String> redisTemplate;
    private final String baseUrl;
    private volatile @Nullable RateLimitSnapshot latestRateLimit;

    @Autowired
    public AbuseIpDbClient(
            ObjectMapper objectMapper,
            @Qualifier("stringStringRedisTemplate") RedisTemplate<String, String> redisTemplate
    ) {
        this(
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build(),
                objectMapper,
                redisTemplate,
                DEFAULT_BASE_URL
        );
    }

    public AbuseIpDbClient(
            HttpClient httpClient,
            ObjectMapper objectMapper,
            @Nullable RedisTemplate<String, String> redisTemplate,
            String baseUrl
    ) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.redisTemplate = redisTemplate;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    public CheckCallResult check(String ip, int maxAgeInDays, String apiKey, int timeoutMs) {
        return check(ip, maxAgeInDays, apiKey, timeoutMs, true);
    }

    public CheckCallResult check(String ip, int maxAgeInDays, String apiKey, int timeoutMs, boolean verbose) {
        String url = baseUrl + "/api/v2/check?ipAddress="
                + urlEncode(ip) + "&maxAgeInDays=" + maxAgeInDays
                + (verbose ? "&verbose" : "");
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Accept", "application/json")
                .header("Key", apiKey)
                .GET()
                .build();
        try {
            RawResponse response = send(request);
            RateLimitSnapshot rateLimit = recordRateLimit(response.headers());
            if (response.status() == 429) {
                return CheckCallResult.rateLimited(rateLimit);
            }
            if (response.status() < 200 || response.status() >= 300) {
                log.warn("AbuseIPDB check returned HTTP {}", response.status());
                return CheckCallResult.failed("HTTP " + response.status(), rateLimit);
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            if (data.isMissingNode() || data.isNull()) {
                return CheckCallResult.failed("Malformed response", rateLimit);
            }
            List<String> hostnames = new ArrayList<>();
            if (data.path("hostnames").isArray()) {
                for (JsonNode node : data.path("hostnames")) {
                    if (node.isTextual() && !node.asText().isBlank()) {
                        hostnames.add(node.asText());
                    }
                }
            }
            List<ReportEntry> reports = new ArrayList<>();
            JsonNode reportsNode = data.path("reports");
            if (reportsNode.isArray()) {
                for (JsonNode node : reportsNode) {
                    if (reports.size() >= MAX_STORED_REPORTS) {
                        break;
                    }
                    List<Integer> categories = new ArrayList<>();
                    JsonNode catNode = node.path("categories");
                    if (catNode.isArray()) {
                        for (JsonNode item : catNode) {
                            if (item.isInt()) {
                                categories.add(item.asInt());
                            }
                        }
                    }
                    reports.add(new ReportEntry(
                            parseDateTime(textOrNull(node, "reportedAt")),
                            textOrNull(node, "comment"),
                            List.copyOf(categories),
                            textOrNull(node, "reporterCountryCode"),
                            textOrNull(node, "reporterCountryName")
                    ));
                }
            }
            OffsetDateTime lastReportedAt = parseDateTime(textOrNull(data, "lastReportedAt"));
            CheckPayload payload = new CheckPayload(
                    textOrNull(data, "ipAddress"),
                    data.path("abuseConfidenceScore").isNumber() ? data.path("abuseConfidenceScore").asInt() : null,
                    data.path("totalReports").isNumber() ? data.path("totalReports").asInt() : null,
                    data.path("numDistinctUsers").isNumber() ? data.path("numDistinctUsers").asInt() : null,
                    lastReportedAt,
                    textOrNull(data, "usageType"),
                    textOrNull(data, "isp"),
                    textOrNull(data, "domain"),
                    List.copyOf(hostnames),
                    textOrNull(data, "countryCode"),
                    data.path("isWhitelisted").isBoolean() ? data.path("isWhitelisted").asBoolean() : null,
                    data.path("isTor").isBoolean() ? data.path("isTor").asBoolean() : null,
                    List.copyOf(reports)
            );
            return CheckCallResult.ok(payload, rateLimit);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return CheckCallResult.failed("Request interrupted", latestRateLimit);
        } catch (Exception exception) {
            log.warn("AbuseIPDB check failed: {}", exception.getClass().getSimpleName());
            return CheckCallResult.failed("Upstream request failed", latestRateLimit);
        }
    }

    public ReportCallResult report(
            String ip,
            List<Integer> categories,
            String comment,
            @Nullable OffsetDateTime timestamp,
            String apiKey,
            int timeoutMs
    ) {
        StringBuilder form = new StringBuilder();
        form.append("ip=").append(urlEncode(ip));
        form.append("&categories=").append(urlEncode(AbuseIpDbSettingsService.formatCategories(categories)));
        if (comment != null && !comment.isBlank()) {
            form.append("&comment=").append(urlEncode(comment));
        }
        if (timestamp != null) {
            form.append("&timestamp=").append(urlEncode(timestamp.withOffsetSameInstant(ZoneOffset.UTC)
                    .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)));
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v2/report"))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(form.toString(), StandardCharsets.UTF_8))
                .build();
        try {
            RawResponse response = send(request);
            RateLimitSnapshot rateLimit = recordRateLimit(response.headers());
            if (response.status() == 429) {
                return ReportCallResult.failed(429, "Rate limit exceeded", rateLimit);
            }
            if (response.status() < 200 || response.status() >= 300) {
                log.warn("AbuseIPDB report returned HTTP {}", response.status());
                return ReportCallResult.failed(response.status(), "HTTP " + response.status(), rateLimit);
            }
            return ReportCallResult.ok(response.status(), rateLimit);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return ReportCallResult.failed(0, "Request interrupted", latestRateLimit);
        } catch (Exception exception) {
            log.warn("AbuseIPDB report failed: {}", exception.getClass().getSimpleName());
            return ReportCallResult.failed(0, "Upstream request failed", latestRateLimit);
        }
    }

    public BulkReportCallResult bulkReport(String csvContent, String apiKey, int timeoutMs) {
        String boundary = "----SparkleAbuseIpDb" + UUID.randomUUID().toString().replace("-", "");
        byte[] body = buildMultipartBody(boundary, csvContent);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v2/bulk-report"))
                .timeout(Duration.ofMillis(Math.max(timeoutMs, 15_000)))
                .header("Accept", "application/json")
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        try {
            RawResponse response = send(request);
            RateLimitSnapshot rateLimit = recordRateLimit(response.headers());
            if (response.status() == 429) {
                return BulkReportCallResult.failed(429, "Rate limit exceeded", rateLimit);
            }
            if (response.status() < 200 || response.status() >= 300) {
                log.warn("AbuseIPDB bulk-report returned HTTP {}", response.status());
                return BulkReportCallResult.failed(response.status(), "HTTP " + response.status(), rateLimit);
            }
            int saved = -1;
            int invalid = 0;
            try {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                if (data.path("savedReports").isNumber()) {
                    saved = data.path("savedReports").asInt();
                }
                if (data.path("invalidReports").isArray()) {
                    invalid = data.path("invalidReports").size();
                }
            } catch (Exception ignored) {
                // Keep HTTP success even if optional counters are absent
            }
            return BulkReportCallResult.ok(response.status(), saved, invalid, rateLimit);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return BulkReportCallResult.failed(0, "Request interrupted", latestRateLimit);
        } catch (Exception exception) {
            log.warn("AbuseIPDB bulk-report failed: {}", exception.getClass().getSimpleName());
            return BulkReportCallResult.failed(0, "Upstream request failed", latestRateLimit);
        }
    }

    public @Nullable RateLimitSnapshot currentRateLimit() {
        if (latestRateLimit != null) {
            return latestRateLimit;
        }
        if (redisTemplate == null) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().get(RedisKeyConstant.ABUSEIPDB_RATE_LIMIT.getKey());
            if (raw != null && !raw.isBlank()) {
                RateLimitSnapshot parsed = objectMapper.readValue(raw, RateLimitSnapshot.class);
                latestRateLimit = parsed;
                return parsed;
            }
        } catch (Exception exception) {
            log.debug("Unable to read cached AbuseIPDB rate limit: {}", exception.getMessage());
        }
        return null;
    }

    private RawResponse send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        byte[] body;
        try (InputStream stream = response.body()) {
            body = readBounded(stream, MAX_RESPONSE_BYTES);
        }
        return new RawResponse(response.statusCode(), response.headers(), body);
    }

    private static byte[] readBounded(InputStream stream, int maxBytes) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int total = 0;
        int read;
        while ((read = stream.read(buffer)) != -1) {
            if (total + read > maxBytes) {
                throw new IOException("AbuseIPDB response exceeded maximum allowed size");
            }
            output.write(buffer, 0, read);
            total += read;
        }
        return output.toByteArray();
    }

    private byte[] buildMultipartBody(String boundary, String csvContent) {
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"csv\"; filename=\"report.csv\"\r\n"
                + "Content-Type: text/csv; charset=utf-8\r\n\r\n";
        String footer = "\r\n--" + boundary + "--\r\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(header.getBytes(StandardCharsets.UTF_8));
        out.writeBytes(csvContent.getBytes(StandardCharsets.UTF_8));
        out.writeBytes(footer.getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private RateLimitSnapshot recordRateLimit(HttpHeaders headers) {
        Integer limit = parseHeaderInt(headers, "X-RateLimit-Limit");
        Integer remaining = parseHeaderInt(headers, "X-RateLimit-Remaining");
        Long resetEpoch = parseHeaderLong(headers, "X-RateLimit-Reset");
        Integer retryAfter = parseHeaderInt(headers, "Retry-After");
        if (limit == null && remaining == null && resetEpoch == null && retryAfter == null) {
            return latestRateLimit;
        }
        RateLimitSnapshot prev = latestRateLimit;
        OffsetDateTime resetAt = resetEpoch != null
                ? OffsetDateTime.ofInstant(Instant.ofEpochSecond(resetEpoch), ZoneOffset.UTC)
                : prev == null ? null : prev.resetAt();
        RateLimitSnapshot snapshot = new RateLimitSnapshot(
                limit != null ? limit : prev == null ? null : prev.limit(),
                remaining != null ? remaining : prev == null ? null : prev.remaining(),
                resetAt,
                retryAfter,
                OffsetDateTime.now(ZoneOffset.UTC)
        );
        latestRateLimit = snapshot;
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(
                        RedisKeyConstant.ABUSEIPDB_RATE_LIMIT.getKey(),
                        objectMapper.writeValueAsString(snapshot),
                        RATE_LIMIT_CACHE_TTL
                );
            } catch (Exception exception) {
                log.debug("Unable to persist AbuseIPDB rate limit snapshot: {}", exception.getMessage());
            }
        }
        return snapshot;
    }

    private static @Nullable Integer parseHeaderInt(HttpHeaders headers, String name) {
        return headers.firstValue(name).map(String::trim).map(v -> {
            try {
                return Integer.parseInt(v);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }).orElse(null);
    }

    private static @Nullable Long parseHeaderLong(HttpHeaders headers, String name) {
        return headers.firstValue(name).map(String::trim).map(v -> {
            try {
                return Long.parseLong(v);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }).orElse(null);
    }

    private static @Nullable String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isTextual()) {
            String text = value.asText();
            return text.isBlank() ? null : text;
        }
        return null;
    }

    private static @Nullable OffsetDateTime parseDateTime(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private record RawResponse(int status, HttpHeaders headers, byte[] body) {
    }

    public record RateLimitSnapshot(
            @Schema(description = "Reported API rate limit ceiling.", nullable = true) Integer limit,
            @Schema(description = "Reported remaining API quota.", nullable = true) Integer remaining,
            @Schema(description = "When the current quota window resets.", nullable = true) OffsetDateTime resetAt,
            @Schema(description = "Retry-After seconds when rate limited.", nullable = true) Integer retryAfterSeconds,
            @Schema(description = "Timestamp when this snapshot was observed.") OffsetDateTime observedAt
    ) {
    }

    public record ReportEntry(
            @Nullable OffsetDateTime reportedAt,
            @Nullable String comment,
            List<Integer> categories,
            @Nullable String reporterCountryCode,
            @Nullable String reporterCountryName
    ) {
        public ReportEntry {
            categories = categories == null ? List.of() : List.copyOf(categories);
        }
    }

    public record CheckPayload(
            String ipAddress,
            Integer abuseConfidenceScore,
            Integer totalReports,
            Integer numDistinctUsers,
            OffsetDateTime lastReportedAt,
            String usageType,
            String isp,
            String domain,
            List<String> hostnames,
            String countryCode,
            Boolean isWhitelisted,
            Boolean isTor,
            List<ReportEntry> reports
    ) {
        public CheckPayload {
            hostnames = hostnames == null ? List.of() : List.copyOf(hostnames);
            reports = reports == null ? List.of() : List.copyOf(reports);
        }
    }

    public record CheckCallResult(
            boolean success,
            boolean rateLimited,
            @Nullable CheckPayload payload,
            @Nullable String errorSummary,
            @Nullable RateLimitSnapshot rateLimit
    ) {
        static CheckCallResult ok(CheckPayload payload, @Nullable RateLimitSnapshot rateLimit) {
            return new CheckCallResult(true, false, payload, null, rateLimit);
        }

        static CheckCallResult rateLimited(@Nullable RateLimitSnapshot rateLimit) {
            return new CheckCallResult(false, true, null, "Rate limit exceeded", rateLimit);
        }

        static CheckCallResult failed(String errorSummary, @Nullable RateLimitSnapshot rateLimit) {
            return new CheckCallResult(false, false, null, errorSummary, rateLimit);
        }
    }

    public record ReportCallResult(
            boolean success,
            int statusCode,
            @Nullable String errorSummary,
            @Nullable RateLimitSnapshot rateLimit
    ) {
        static ReportCallResult ok(int statusCode, @Nullable RateLimitSnapshot rateLimit) {
            return new ReportCallResult(true, statusCode, null, rateLimit);
        }

        static ReportCallResult failed(int statusCode, String errorSummary, @Nullable RateLimitSnapshot rateLimit) {
            return new ReportCallResult(false, statusCode, errorSummary, rateLimit);
        }
    }

    public record BulkReportCallResult(
            boolean success,
            int statusCode,
            int savedReports,
            int invalidReports,
            @Nullable String errorSummary,
            @Nullable RateLimitSnapshot rateLimit
    ) {
        static BulkReportCallResult ok(int statusCode, int savedReports, int invalidReports,
                                       @Nullable RateLimitSnapshot rateLimit) {
            return new BulkReportCallResult(true, statusCode, savedReports, invalidReports, null, rateLimit);
        }

        static BulkReportCallResult failed(int statusCode, String errorSummary,
                                           @Nullable RateLimitSnapshot rateLimit) {
            return new BulkReportCallResult(false, statusCode, 0, 0, errorSummary, rateLimit);
        }
    }
}
