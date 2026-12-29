package com.ghostchu.btn.sparkle.service.renderer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class ExternalRendererClient {
    public static final String HEADER_TIMESTAMP = "X-Sparkle-Timestamp";
    public static final String HEADER_NONCE = "X-Sparkle-Nonce";
    public static final String HEADER_SIGNATURE = "X-Sparkle-Signature";
    private static final int MAX_RESPONSE_BYTES = 5 * 1024 * 1024;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .version(HttpClient.Version.HTTP_2)
            .build();

    public ExternalRenderResult renderProxy(
            RendererTarget node,
            ExternalRenderRequest req
    ) throws RendererClientException {
        try {
            Map<String, Object> bodyMap = toWireMap(req);
            byte[] body = objectMapper.writeValueAsBytes(bodyMap);
            String path = "/v1/render";
            URI uri = URI.create(normalizeBaseUrl(node.baseUrl()) + path);
            String timestamp = Long.toString(System.currentTimeMillis());
            String nonce = UUID.randomUUID().toString();
            String signature = sign(node.secretKey(), "POST", path, timestamp, nonce, body);

            HttpRequest httpReq = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(Math.max(1000, node.timeoutMs())))
                    .header("Content-Type", "application/json")
                    .header("Accept", "image/webp, image/png")
                    .header(HEADER_TIMESTAMP, timestamp)
                    .header(HEADER_NONCE, nonce)
                    .header(HEADER_SIGNATURE, signature)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();

            HttpResponse<InputStream> response = httpClient.send(httpReq, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            try (InputStream stream = response.body()) {
                byte[] bytes = readBounded(stream, MAX_RESPONSE_BYTES);
                if (status < 200 || status >= 300) {
                    throw new RendererClientException(status, "Renderer returned HTTP " + status);
                }
                if (bytes.length == 0) {
                    throw new RendererClientException(502, "Renderer returned empty image");
                }
                String contentType = response.headers()
                        .firstValue("Content-Type")
                        .orElse("webp".equals(req.normalizedFormat()) ? "image/webp" : "image/png");
                long expiresAt = req.ttlSeconds() == null
                        ? 0L
                        : System.currentTimeMillis() + req.ttlSeconds() * 1000L;
                return new ExternalRenderResult(
                        ExternalRendererDeliveryMode.PROXY,
                        bytes,
                        null,
                        contentType,
                        shortHash(bytes),
                        expiresAt,
                        node.id()
                );
            }
        } catch (RendererClientException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RendererClientException(0, "Renderer request failed: " + ex.getClass().getSimpleName(), ex);
        }
    }

    public ExternalRenderResult renderAndStore(
            RendererTarget node,
            ExternalRenderRequest req
    ) throws RendererClientException {
        try {
            Map<String, Object> bodyMap = toWireMap(req);
            if (req.cacheKey() == null || req.cacheKey().isBlank()) {
                throw new RendererClientException(400, "cacheKey is required for DIRECT_REDIRECT");
            }
            if (req.ttlSeconds() == null || req.ttlSeconds() < 10) {
                bodyMap.put("ttlSeconds", 3600);
            }
            byte[] body = objectMapper.writeValueAsBytes(bodyMap);
            String path = "/v1/render-store";
            URI uri = URI.create(normalizeBaseUrl(node.baseUrl()) + path);
            String timestamp = Long.toString(System.currentTimeMillis());
            String nonce = UUID.randomUUID().toString();
            String signature = sign(node.secretKey(), "POST", path, timestamp, nonce, body);

            HttpRequest httpReq = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(Math.max(1000, node.timeoutMs())))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header(HEADER_TIMESTAMP, timestamp)
                    .header(HEADER_NONCE, nonce)
                    .header(HEADER_SIGNATURE, signature)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();

            HttpResponse<InputStream> response = httpClient.send(httpReq, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            try (InputStream stream = response.body()) {
                byte[] bytes = readBounded(stream, 65_536);
                if (status < 200 || status >= 300) {
                    throw new RendererClientException(status, "Renderer returned HTTP " + status);
                }
                JsonNode json = objectMapper.readTree(bytes);
                String publicPath = json.path("publicPath").asText("");
                String publicUrl = json.path("publicUrl").asText("");
                String resolvedUrl = resolvePublicUrl(node, publicPath, publicUrl);
                if (resolvedUrl.isBlank()) {
                    throw new RendererClientException(502, "Renderer did not return a public artifact URL");
                }
                String contentType = json.path("contentType").asText("image/webp");
                long expiresAt = json.path("expiresAtEpochMs").asLong(
                        System.currentTimeMillis() + (req.ttlSeconds() == null ? 3600 : req.ttlSeconds()) * 1000L);
                String artifactId = json.path("artifactId").asText("");
                return new ExternalRenderResult(
                        ExternalRendererDeliveryMode.DIRECT_REDIRECT,
                        null,
                        resolvedUrl,
                        contentType,
                        artifactId.isBlank() ? shortHash(resolvedUrl.getBytes(StandardCharsets.UTF_8)) : "\"" + artifactId + "\"",
                        expiresAt,
                        node.id()
                );
            }
        } catch (RendererClientException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RendererClientException(0, "Renderer store request failed: " + ex.getClass().getSimpleName(), ex);
        }
    }

    public RendererStatusResult checkStatus(RendererTarget node) {
        long start = System.currentTimeMillis();
        try {
            String path = "/v1/status";
            URI uri = URI.create(normalizeBaseUrl(node.baseUrl()) + path);
            String timestamp = Long.toString(System.currentTimeMillis());
            String nonce = UUID.randomUUID().toString();
            String signature = sign(node.secretKey(), "GET", path, timestamp, nonce, new byte[0]);

            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(Math.min(10_000, Math.max(1000, node.timeoutMs()))))
                    .header("Accept", "application/json")
                    .header(HEADER_TIMESTAMP, timestamp)
                    .header(HEADER_NONCE, nonce)
                    .header(HEADER_SIGNATURE, signature)
                    .GET()
                    .build();

            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            long latencyMs = System.currentTimeMillis() - start;
            try (InputStream stream = response.body()) {
                byte[] bytes = readBounded(stream, 65_536);
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    return new RendererStatusResult(false, response.statusCode(), latencyMs, null,
                            null, null, 0, 0, 0, 0, "HTTP " + response.statusCode());
                }
                JsonNode json = objectMapper.readTree(bytes);
                return new RendererStatusResult(
                        true,
                        response.statusCode(),
                        latencyMs,
                        json.path("version").asText(null),
                        json.path("metadataStore").asText(null),
                        json.path("defaultFormat").asText(null),
                        json.path("cachedArtifacts").asInt(0),
                        json.path("activeRenders").asInt(0),
                        json.path("maxConcurrency").asInt(0),
                        json.path("queueDepth").asInt(0),
                        null
                );
            }
        } catch (Exception ex) {
            long latencyMs = System.currentTimeMillis() - start;
            return new RendererStatusResult(false, 0, latencyMs, null, null, null, 0, 0, 0, 0,
                    ex.getClass().getSimpleName());
        }
    }

    private static Map<String, Object> toWireMap(ExternalRenderRequest req) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("html", req.html());
        map.put("css", req.css() == null ? "" : req.css());
        map.put("js", req.js() == null ? "" : req.js());
        map.put("width", req.width());
        map.put("height", req.height());
        map.put("scaleFactor", req.scaleFactor());
        map.put("format", req.normalizedFormat());
        map.put("payload", req.payload() == null ? Map.of() : req.payload());
        if (req.cacheKey() != null && !req.cacheKey().isBlank()) {
            map.put("cacheKey", req.cacheKey());
        }
        if (req.ttlSeconds() != null && req.ttlSeconds() > 0) {
            map.put("ttlSeconds", req.ttlSeconds());
        }
        return map;
    }

    private static String resolvePublicUrl(RendererTarget node, String publicPath, String returnedUrl) {
        if (node.publicBaseUrl() != null && !node.publicBaseUrl().isBlank() && !publicPath.isBlank()) {
            return normalizeBaseUrl(node.publicBaseUrl()) + (publicPath.startsWith("/") ? publicPath : "/" + publicPath);
        }
        if (returnedUrl != null && (returnedUrl.startsWith("http://") || returnedUrl.startsWith("https://"))) {
            return returnedUrl;
        }
        if (!publicPath.isBlank()) {
            return normalizeBaseUrl(node.baseUrl()) + (publicPath.startsWith("/") ? publicPath : "/" + publicPath);
        }
        return "";
    }

    public static String sign(
            String secret,
            String method,
            String path,
            String timestamp,
            String nonce,
            byte[] rawBody
    ) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            String bodyHash = HexFormat.of().formatHex(sha256.digest(rawBody == null ? new byte[0] : rawBody));
            String canonical = method.toUpperCase(Locale.ROOT)
                    + "\n" + path
                    + "\n" + timestamp
                    + "\n" + nonce
                    + "\n" + bodyHash;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec((secret == null ? "" : secret).getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", ex);
        }
    }

    public static String normalizeBaseUrl(String baseUrl) {
        String trimmed = baseUrl == null ? "" : baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String shortHash(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return "\"" + HexFormat.of().formatHex(md.digest(bytes)).substring(0, 16) + "\"";
        } catch (Exception ex) {
            return "\"" + Base64.getUrlEncoder().withoutPadding().encodeToString(
                    new byte[]{(byte) bytes.length}) + "\"";
        }
    }

    private static byte[] readBounded(InputStream in, int maxBytes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new RendererClientException(502, "Renderer response exceeds size limit");
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    public record RendererTarget(
            long id,
            String name,
            String baseUrl,
            String publicBaseUrl,
            ExternalRendererDeliveryMode deliveryMode,
            String secretKey,
            int baseWeight,
            int timeoutMs
    ) {
    }

    public record RendererStatusResult(
            boolean reachable,
            int httpStatus,
            long latencyMs,
            String version,
            String metadataStore,
            String defaultFormat,
            int cachedArtifacts,
            int activeRenders,
            int maxConcurrency,
            int queueDepth,
            String error
    ) {
    }

    public static class RendererClientException extends Exception {
        private final int statusCode;

        public RendererClientException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public RendererClientException(int statusCode, String message, Throwable cause) {
            super(message, cause);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }
}
