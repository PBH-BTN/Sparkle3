package com.ghostchu.btn.sparkle.service.signature;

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
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class SignatureRenderClient {
    public static final String HEADER_TIMESTAMP = "X-Sparkle-Timestamp";
    public static final String HEADER_NONCE = "X-Sparkle-Nonce";
    public static final String HEADER_SIGNATURE = "X-Sparkle-Signature";
    private static final int MAX_RESPONSE_BYTES = 5 * 1024 * 1024;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .version(HttpClient.Version.HTTP_2)
            .build();

    public byte[] render(
            RendererTarget node,
            RenderPayload payload
    ) throws RendererClientException {
        try {
            byte[] body = objectMapper.writeValueAsBytes(payload);
            String path = "/v1/render";
            URI uri = URI.create(normalizeBaseUrl(node.baseUrl()) + path);
            String timestamp = Long.toString(System.currentTimeMillis());
            String nonce = UUID.randomUUID().toString();
            String signature = sign(node.secretKey(), "POST", path, timestamp, nonce, body);

            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(Math.max(1000, node.timeoutMs())))
                    .header("Content-Type", "application/json")
                    .header("Accept", "image/png, image/webp")
                    .header(HEADER_TIMESTAMP, timestamp)
                    .header(HEADER_NONCE, nonce)
                    .header(HEADER_SIGNATURE, signature)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();

            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();
            try (InputStream stream = response.body()) {
                byte[] responseBytes = readBounded(stream, MAX_RESPONSE_BYTES);
                if (status < 200 || status >= 300) {
                    throw new RendererClientException(status, "Renderer returned HTTP " + status);
                }
                if (responseBytes.length == 0) {
                    throw new RendererClientException(502, "Renderer returned empty image");
                }
                return responseBytes;
            }
        } catch (RendererClientException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RendererClientException(0, "Renderer request failed: " + ex.getClass().getSimpleName(), ex);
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
                            0, 0, 0, "HTTP " + response.statusCode());
                }
                JsonNode json = objectMapper.readTree(bytes);
                return new RendererStatusResult(
                        true,
                        response.statusCode(),
                        latencyMs,
                        json.path("version").asText(null),
                        json.path("activeRenders").asInt(0),
                        json.path("maxConcurrency").asInt(0),
                        json.path("queueDepth").asInt(0),
                        null
                );
            }
        } catch (Exception ex) {
            long latencyMs = System.currentTimeMillis() - start;
            return new RendererStatusResult(false, 0, latencyMs, null, 0, 0, 0, ex.getClass().getSimpleName());
        }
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
            String canonical = method.toUpperCase(java.util.Locale.ROOT)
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
            String secretKey,
            int baseWeight,
            int timeoutMs
    ) {
    }

    public record RenderPayload(
            String html,
            String css,
            String js,
            int width,
            int height,
            double scaleFactor,
            String format,
            Map<String, Object> payload
    ) {
    }

    public record RendererStatusResult(
            boolean reachable,
            int httpStatus,
            long latencyMs,
            String version,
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
