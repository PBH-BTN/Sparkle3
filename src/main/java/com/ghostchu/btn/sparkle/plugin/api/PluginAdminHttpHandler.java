package com.ghostchu.btn.sparkle.plugin.api;

/**
 * Handles admin HTTP requests routed to {@code /api/admin/plugins/{pluginId}/api/**}.
 */
@FunctionalInterface
public interface PluginAdminHttpHandler {
    PluginHttpResponse handle(PluginHttpRequest request) throws Exception;
}
