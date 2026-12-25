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
     * Called after the plugin's Spring child {@code ApplicationContext} is refreshed and
     * discovered extension beans are registered. Plugins can override this method for
     * additional startup wiring (such as registering admin menu items) or rely purely on
     * Spring annotations ({@code @Service}, {@code @Component}, {@code @Autowired}, {@code @PostConstruct}).
     */
    default void onEnable(PluginContext context) throws Exception {
    }

    /**
     * Called when Sparkle3 shuts down or unloads the plugin.
     */
    default void onDisable() throws Exception {
    }
}
