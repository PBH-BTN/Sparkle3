package com.ghostchu.btn.sparkle.plugin.runtime;

import com.ghostchu.btn.sparkle.plugin.api.PluginAdminHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.PluginDescriptor;
import com.ghostchu.btn.sparkle.plugin.api.PluginMenuItem;
import com.ghostchu.btn.sparkle.plugin.api.PluginPingHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.SparklePlugin;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;

public class ManagedPlugin {
    private final PluginDescriptor descriptor;
    private final Path jarPath;
    private final OffsetDateTime loadedAt;
    private volatile @Nullable PluginClassLoader classLoader;
    private volatile @Nullable ConfigurableApplicationContext pluginApplicationContext;
    private volatile @Nullable SparklePlugin instance;
    private volatile PluginState state;
    private volatile @Nullable String errorMessage;
    private volatile List<PluginMenuItem> menuItems = List.of();
    private volatile @Nullable PluginAdminHttpHandler httpHandler;
    private volatile @Nullable PluginPingHttpHandler pingHttpHandler;
    private volatile @Nullable DefaultPluginMqClient mqClient;
    private volatile boolean hasUi;

    public ManagedPlugin(PluginDescriptor descriptor, Path jarPath, OffsetDateTime loadedAt) {
        this.descriptor = descriptor;
        this.jarPath = jarPath;
        this.loadedAt = loadedAt;
        this.state = PluginState.LOADED;
    }

    public PluginDescriptor getDescriptor() {
        return descriptor;
    }

    public Path getJarPath() {
        return jarPath;
    }

    public OffsetDateTime getLoadedAt() {
        return loadedAt;
    }

    public @Nullable PluginClassLoader getClassLoader() {
        return classLoader;
    }

    public void setClassLoader(@Nullable PluginClassLoader classLoader) {
        this.classLoader = classLoader;
    }

    public @Nullable ConfigurableApplicationContext getPluginApplicationContext() {
        return pluginApplicationContext;
    }

    public void setPluginApplicationContext(@Nullable ConfigurableApplicationContext pluginApplicationContext) {
        this.pluginApplicationContext = pluginApplicationContext;
    }

    public @Nullable SparklePlugin getInstance() {
        return instance;
    }

    public void setInstance(@Nullable SparklePlugin instance) {
        this.instance = instance;
    }

    public PluginState getState() {
        return state;
    }

    public void setState(PluginState state) {
        this.state = state;
    }

    public @Nullable String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(@Nullable String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public List<PluginMenuItem> getMenuItems() {
        return menuItems;
    }

    public void setMenuItems(List<PluginMenuItem> menuItems) {
        this.menuItems = menuItems == null ? List.of() : List.copyOf(menuItems);
    }

    public @Nullable PluginAdminHttpHandler getHttpHandler() {
        return httpHandler;
    }

    public void setHttpHandler(@Nullable PluginAdminHttpHandler httpHandler) {
        this.httpHandler = httpHandler;
    }

    public @Nullable PluginPingHttpHandler getPingHttpHandler() {
        return pingHttpHandler;
    }

    public void setPingHttpHandler(@Nullable PluginPingHttpHandler pingHttpHandler) {
        this.pingHttpHandler = pingHttpHandler;
    }

    public @Nullable DefaultPluginMqClient getMqClient() {
        return mqClient;
    }

    public void setMqClient(@Nullable DefaultPluginMqClient mqClient) {
        this.mqClient = mqClient;
    }

    public boolean isHasUi() {
        return hasUi;
    }

    public void setHasUi(boolean hasUi) {
        this.hasUi = hasUi;
    }
}
