package com.ghostchu.btn.sparkle.plugin.api;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * HTTP response returned by a {@link PluginAdminHttpHandler}.
 */
public record PluginHttpResponse(
        int status,
        String contentType,
        Map<String, String> headers,
        byte[] body
) {
    public static final String APPLICATION_JSON = "application/json;charset=UTF-8";
    public static final String TEXT_PLAIN = "text/plain;charset=UTF-8";

    public static PluginHttpResponse okJson(String json) {
        return new PluginHttpResponse(200, APPLICATION_JSON, Map.of(), json.getBytes(StandardCharsets.UTF_8));
    }

    public static PluginHttpResponse createdJson(String json) {
        return new PluginHttpResponse(201, APPLICATION_JSON, Map.of(), json.getBytes(StandardCharsets.UTF_8));
    }

    public static PluginHttpResponse okText(String text) {
        return new PluginHttpResponse(200, TEXT_PLAIN, Map.of(), text.getBytes(StandardCharsets.UTF_8));
    }

    public static PluginHttpResponse noContent() {
        return new PluginHttpResponse(204, APPLICATION_JSON, Map.of(), new byte[0]);
    }

    public static PluginHttpResponse noContent(Map<String, String> headers) {
        return new PluginHttpResponse(204, null, headers == null ? Map.of() : headers, new byte[0]);
    }

    public static PluginHttpResponse notModified(Map<String, String> headers) {
        return new PluginHttpResponse(304, null, headers == null ? Map.of() : headers, new byte[0]);
    }

    public static PluginHttpResponse binary(int status, String contentType, Map<String, String> headers, byte[] body) {
        return new PluginHttpResponse(status, contentType, headers == null ? Map.of() : headers, body == null ? new byte[0] : body);
    }

    public static PluginHttpResponse errorJson(int status, String message) {
        String escaped = message == null ? "" : message
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
        String payload = "{\"success\":false,\"message\":\"" + escaped + "\",\"data\":null}";
        return new PluginHttpResponse(status, APPLICATION_JSON, Map.of(), payload.getBytes(StandardCharsets.UTF_8));
    }

    public static PluginHttpResponse badRequest(String message) {
        return errorJson(400, message);
    }

    public static PluginHttpResponse notFound(String message) {
        return errorJson(404, message);
    }
}
