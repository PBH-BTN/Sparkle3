package com.ghostchu.btn.sparkle.plugin.api;

import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * HTTP request forwarded from {@code /ping/plugins/{pluginId}/**} to a plugin
 * {@link PluginPingHttpHandler}.
 */
public record PluginPingRequest(
        String method,
        String path,
        Map<String, List<String>> queryParams,
        Map<String, String> headers,
        byte[] body,
        @Nullable String remoteAddr,
        @Nullable Long userappId,
        @Nullable Long userappOwnerId,
        boolean userappSuspended,
        boolean powValidated
) {
    public String bodyAsString() {
        return body == null || body.length == 0 ? "" : new String(body, StandardCharsets.UTF_8);
    }

    public @Nullable String queryParam(String name) {
        if (queryParams == null || name == null) {
            return null;
        }
        List<String> values = queryParams.get(name);
        return (values == null || values.isEmpty()) ? null : values.getFirst();
    }

    public @Nullable String header(String name) {
        if (headers == null || name == null) {
            return null;
        }
        String direct = headers.get(name);
        if (direct != null) {
            return direct;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        String exactLower = headers.get(lower);
        if (exactLower != null) {
            return exactLower;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
