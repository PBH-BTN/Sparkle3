package com.ghostchu.btn.sparkle.plugin.api;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * HTTP request forwarded from {@code /api/admin/plugins/{pluginId}/api/**} to a plugin handler.
 */
public record PluginHttpRequest(
        String method,
        String path,
        Map<String, List<String>> queryParams,
        Map<String, String> headers,
        byte[] body,
        @Nullable Long operatorUserId,
        @Nullable String operatorUsername,
        boolean administrator
) {
    public String bodyAsString() {
        return body == null || body.length == 0 ? "" : new String(body, StandardCharsets.UTF_8);
    }

    public @Nullable String queryParam(String name) {
        if (queryParams == null) {
            return null;
        }
        List<String> values = queryParams.get(name);
        return (values == null || values.isEmpty()) ? null : values.getFirst();
    }

    public int queryInt(String name, int defaultValue) {
        String raw = queryParam(name);
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    public long queryLong(String name, long defaultValue) {
        String raw = queryParam(name);
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    public @Nullable Boolean queryBoolean(String name) {
        String raw = queryParam(name);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return Boolean.parseBoolean(raw.trim());
    }
}
