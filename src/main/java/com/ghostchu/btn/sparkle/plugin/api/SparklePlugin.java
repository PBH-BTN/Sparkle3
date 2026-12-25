package com.ghostchu.btn.sparkle.plugin.api;

/**
 * Entry point implemented by external Sparkle3 JAR plugins.
 */
public interface SparklePlugin {
    /**
     * Called right after the plugin class is instantiated and before {@link #onEnable(PluginContext)}.
     */
    default void onLoad(PluginContext context) throws Exception {
    }

    /**
     * Called to activate the plugin, run database migrations, and register providers/listeners/menus.
     */
    void onEnable(PluginContext context) throws Exception;

    /**
     * Called when Sparkle3 shuts down or unloads the plugin.
     */
    default void onDisable() throws Exception {
    }
}
