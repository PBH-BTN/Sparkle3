package com.ghostchu.btn.sparkle.plugin.api;

/**
 * Handles public BTN protocol HTTP requests routed to {@code /ping/plugins/{pluginId}/**}.
 */
@FunctionalInterface
public interface PluginPingHttpHandler {
    PluginHttpResponse handle(PluginPingRequest request) throws Exception;
}
