package com.ghostchu.btn.sparkle.plugin.runtime;

import com.ghostchu.btn.sparkle.plugin.api.FlywayMigrationResult;
import com.ghostchu.btn.sparkle.plugin.api.PluginAdminHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.PluginContext;
import com.ghostchu.btn.sparkle.plugin.api.PluginDescriptor;
import com.ghostchu.btn.sparkle.plugin.api.PluginMenuItem;
import com.ghostchu.btn.sparkle.plugin.api.PluginPingHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.ReadOnlyIpTagProvider;
import com.ghostchu.btn.sparkle.plugin.api.SwarmIngestionListener;
import com.ghostchu.btn.sparkle.plugin.api.mq.PluginMqClient;
import com.ghostchu.btn.sparkle.service.ReadOnlyIpTagRegistry;
import com.ghostchu.btn.sparkle.service.SwarmIngestionEventBus;
import com.ghostchu.btn.sparkle.service.btnability.BtnAbilityRegistry;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import com.ghostchu.btn.sparkle.service.btnability.RuleSnapshotCache;
import com.ghostchu.btn.sparkle.service.btnability.SparkleBtnAbility;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public class DefaultPluginContext implements PluginContext {
    private final PluginDescriptor descriptor;
    private final Path dataDirectory;
    private final Path pluginsDirectory;
    private final ClassLoader pluginClassLoader;
    private final ApplicationContext parentApplicationContext;
    private volatile @Nullable ConfigurableApplicationContext pluginApplicationContext;
    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final @Nullable RedisTemplate<String, String> stringRedisTemplate;
    private final @Nullable RedisTemplate<String, Object> objectRedisTemplate;
    private final @Nullable RedisTemplate<String, Long> longRedisTemplate;
    private final TaskStatusService taskStatusService;
    private final TaskScheduler taskScheduler;
    private final @Nullable RuleSnapshotCache ruleSnapshotCache;
    private final RuleProviderRegistry ruleProviderRegistry;
    private final BtnAbilityRegistry btnAbilityRegistry;
    private final ReadOnlyIpTagRegistry readOnlyIpTagRegistry;
    private final SwarmIngestionEventBus swarmIngestionEventBus;
    private final @Nullable PluginMqClient mqClient;
    private final ManagedPlugin managedPlugin;
    private final Logger logger;

    public DefaultPluginContext(
            PluginDescriptor descriptor,
            Path dataDirectory,
            Path pluginsDirectory,
            ClassLoader pluginClassLoader,
            ApplicationContext applicationContext,
            DataSource dataSource,
            PlatformTransactionManager transactionManager,
            @Nullable RedisTemplate<String, String> stringRedisTemplate,
            @Nullable RedisTemplate<String, Object> objectRedisTemplate,
            @Nullable RedisTemplate<String, Long> longRedisTemplate,
            TaskStatusService taskStatusService,
            TaskScheduler taskScheduler,
            @Nullable RuleSnapshotCache ruleSnapshotCache,
            RuleProviderRegistry ruleProviderRegistry,
            ReadOnlyIpTagRegistry readOnlyIpTagRegistry,
            SwarmIngestionEventBus swarmIngestionEventBus,
            @Nullable PluginMqClient mqClient,
            ManagedPlugin managedPlugin
    ) {
        this(descriptor, dataDirectory, pluginsDirectory, pluginClassLoader, applicationContext,
                dataSource, transactionManager, stringRedisTemplate, objectRedisTemplate, longRedisTemplate,
                taskStatusService, taskScheduler, ruleSnapshotCache, ruleProviderRegistry,
                new BtnAbilityRegistry(List.of()), readOnlyIpTagRegistry, swarmIngestionEventBus, mqClient, managedPlugin);
    }

    public DefaultPluginContext(
            PluginDescriptor descriptor,
            Path dataDirectory,
            Path pluginsDirectory,
            ClassLoader pluginClassLoader,
            ApplicationContext applicationContext,
            DataSource dataSource,
            PlatformTransactionManager transactionManager,
            @Nullable RedisTemplate<String, String> stringRedisTemplate,
            @Nullable RedisTemplate<String, Object> objectRedisTemplate,
            @Nullable RedisTemplate<String, Long> longRedisTemplate,
            TaskStatusService taskStatusService,
            TaskScheduler taskScheduler,
            @Nullable RuleSnapshotCache ruleSnapshotCache,
            RuleProviderRegistry ruleProviderRegistry,
            BtnAbilityRegistry btnAbilityRegistry,
            ReadOnlyIpTagRegistry readOnlyIpTagRegistry,
            SwarmIngestionEventBus swarmIngestionEventBus,
            @Nullable PluginMqClient mqClient,
            ManagedPlugin managedPlugin
    ) {
        this.descriptor = descriptor;
        this.dataDirectory = dataDirectory;
        this.pluginsDirectory = pluginsDirectory;
        this.pluginClassLoader = pluginClassLoader;
        this.parentApplicationContext = applicationContext;
        this.dataSource = dataSource;
        this.jdbcTemplate = dataSource == null ? null : new JdbcTemplate(dataSource);
        this.namedParameterJdbcTemplate = dataSource == null ? null : new NamedParameterJdbcTemplate(dataSource);
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectRedisTemplate = objectRedisTemplate;
        this.longRedisTemplate = longRedisTemplate;
        this.taskStatusService = taskStatusService;
        this.taskScheduler = taskScheduler;
        this.ruleSnapshotCache = ruleSnapshotCache;
        this.ruleProviderRegistry = ruleProviderRegistry;
        this.btnAbilityRegistry = btnAbilityRegistry;
        this.readOnlyIpTagRegistry = readOnlyIpTagRegistry;
        this.swarmIngestionEventBus = swarmIngestionEventBus;
        this.mqClient = mqClient;
        this.managedPlugin = managedPlugin;
        this.logger = LoggerFactory.getLogger("sparkle.plugin." + descriptor.id());
    }

    @Override
    public PluginDescriptor getDescriptor() {
        return descriptor;
    }

    @Override
    public Path getDataDirectory() {
        try {
            Files.createDirectories(dataDirectory);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create plugin data directory: " + dataDirectory, e);
        }
        return dataDirectory;
    }

    @Override
    public Path getPluginsDirectory() {
        return pluginsDirectory;
    }

    @Override
    public ClassLoader getPluginClassLoader() {
        return pluginClassLoader;
    }

    public void setPluginApplicationContext(@Nullable ConfigurableApplicationContext pluginApplicationContext) {
        this.pluginApplicationContext = pluginApplicationContext;
    }

    private ApplicationContext activeApplicationContext() {
        ConfigurableApplicationContext child = this.pluginApplicationContext;
        if (child != null && child.isActive()) {
            return child;
        }
        return parentApplicationContext;
    }

    @Override
    public ApplicationContext getApplicationContext() {
        return activeApplicationContext();
    }

    @Override
    public @Nullable ConfigurableApplicationContext getPluginApplicationContext() {
        return pluginApplicationContext;
    }

    @Override
    public ApplicationContext getParentApplicationContext() {
        return parentApplicationContext;
    }

    @Override
    public <T> T getBean(Class<T> type) {
        return activeApplicationContext().getBean(type);
    }

    @Override
    public <T> T getBean(String name, Class<T> type) {
        return activeApplicationContext().getBean(name, type);
    }

    @Override
    public @Nullable <T> T getBeanOrNull(Class<T> type) {
        try {
            return activeApplicationContext().getBean(type);
        } catch (BeansException ignored) {
            return null;
        }
    }

    @Override
    public DataSource getDataSource() {
        return dataSource;
    }

    @Override
    public JdbcTemplate getJdbcTemplate() {
        return jdbcTemplate;
    }

    @Override
    public NamedParameterJdbcTemplate getNamedParameterJdbcTemplate() {
        return namedParameterJdbcTemplate;
    }

    @Override
    public TransactionTemplate getTransactionTemplate() {
        return transactionTemplate;
    }

    @Override
    public @Nullable RedisTemplate<String, String> getStringRedisTemplate() {
        return stringRedisTemplate;
    }

    @Override
    public @Nullable RedisTemplate<String, Object> getObjectRedisTemplate() {
        return objectRedisTemplate;
    }

    @Override
    public @Nullable RedisTemplate<String, Long> getLongRedisTemplate() {
        return longRedisTemplate;
    }

    @Override
    public String redisKey(String suffix) {
        String cleaned = suffix == null ? "" : suffix.replaceAll("^:+", "");
        return "sparkle:plugin:" + descriptor.id() + ":" + cleaned;
    }

    @Override
    public FlywayMigrationResult migrateDatabase(String... locations) {
        if (dataSource == null) {
            throw new IllegalStateException("No DataSource available for plugin database migration");
        }
        return PluginFlywayRunner.migrate(descriptor.id(), dataSource, pluginClassLoader, locations);
    }

    @Override
    public TaskStatusService getTaskStatusService() {
        return taskStatusService;
    }

    @Override
    public TaskScheduler getTaskScheduler() {
        return taskScheduler;
    }

    @Override
    public @Nullable RuleSnapshotCache getRuleSnapshotCache() {
        return ruleSnapshotCache;
    }

    @Override
    public void evictRuleSnapshots() {
        if (ruleSnapshotCache != null) {
            ruleSnapshotCache.evictAll();
        }
    }

    @Override
    public void registerDenyListProvider(IPDenyListRuleProvider provider) {
        ruleProviderRegistry.registerDenyList(descriptor.id(), provider);
        evictRuleSnapshots();
    }

    @Override
    public void registerAllowListProvider(IPAllowListRuleProvider provider) {
        ruleProviderRegistry.registerAllowList(descriptor.id(), provider);
        evictRuleSnapshots();
    }

    @Override
    public void registerPermissiveListProvider(IPPermissiveListRuleProvider provider) {
        ruleProviderRegistry.registerPermissiveList(descriptor.id(), provider);
        evictRuleSnapshots();
    }

    @Override
    public void registerReadOnlyIpTagProvider(ReadOnlyIpTagProvider provider) {
        readOnlyIpTagRegistry.register(descriptor.id(), provider);
    }

    @Override
    public void registerSwarmIngestionListener(SwarmIngestionListener listener) {
        swarmIngestionEventBus.register(descriptor.id(), listener);
    }

    @Override
    public void registerAdminMenu(List<PluginMenuItem> items) {
        Objects.requireNonNull(items, "items");
        List<PluginMenuItem> sorted = items.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(PluginMenuItem::order).thenComparing(PluginMenuItem::id))
                .toList();
        managedPlugin.setMenuItems(sorted);
    }

    @Override
    public void registerAdminHttpHandler(PluginAdminHttpHandler handler) {
        managedPlugin.setHttpHandler(Objects.requireNonNull(handler, "handler"));
    }

    @Override
    public void registerBtnAbility(SparkleBtnAbility ability) {
        btnAbilityRegistry.register(descriptor.id(), ability);
    }

    @Override
    public void registerPingHttpHandler(PluginPingHttpHandler handler) {
        managedPlugin.setPingHttpHandler(Objects.requireNonNull(handler, "handler"));
    }

    @Override
    public @Nullable PluginMqClient getMqClient() {
        return mqClient;
    }

    @Override
    public Logger getLogger() {
        return logger;
    }
}
