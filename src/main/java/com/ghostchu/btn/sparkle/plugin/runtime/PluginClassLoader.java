package com.ghostchu.btn.sparkle.plugin.runtime;

import java.net.URL;
import java.net.URLClassLoader;

/**
 * Isolated parent-first ClassLoader for a Sparkle3 plugin JAR.
 * Delegates shared Sparkle3, Spring, Flyway, Redis, and JDK classes to the host ClassLoader
 * while loading plugin-private classes and embedded resources (migrations, UI assets) from the JAR.
 */
public class PluginClassLoader extends URLClassLoader {
    private final String pluginId;

    public PluginClassLoader(String pluginId, URL jarUrl, ClassLoader parent) {
        super("sparkle-plugin-" + pluginId, new URL[]{jarUrl}, parent);
        this.pluginId = pluginId;
    }

    public String getPluginId() {
        return pluginId;
    }
}
