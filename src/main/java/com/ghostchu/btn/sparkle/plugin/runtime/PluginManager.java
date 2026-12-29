package com.ghostchu.btn.sparkle.plugin.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ghostchu.btn.sparkle.mq.SparkleMqService;
import com.ghostchu.btn.sparkle.plugin.api.PluginAdminHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.PluginDescriptor;
import com.ghostchu.btn.sparkle.plugin.api.PluginPingHttpHandler;
import com.ghostchu.btn.sparkle.plugin.api.ReadOnlyIpTagProvider;
import com.ghostchu.btn.sparkle.plugin.api.SparklePlugin;
import com.ghostchu.btn.sparkle.plugin.api.SwarmIngestionListener;
import com.ghostchu.btn.sparkle.service.ReadOnlyIpTagRegistry;
import com.ghostchu.btn.sparkle.service.SwarmIngestionEventBus;
import com.ghostchu.btn.sparkle.service.btnability.BtnAbilityRegistry;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import com.ghostchu.btn.sparkle.service.btnability.RuleSnapshotCache;
import com.ghostchu.btn.sparkle.service.btnability.SparkleBtnAbility;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskKind;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.SimpleAsyncTaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * Discovers, loads, activates, and manages external JAR plugins stored under the
 * configured plugins directory ({@code data/plugins} by default).
 */
@Service
@Slf4j
public class PluginManager {
    public static final String DESCRIPTOR_PATH = "META-INF/sparkle-plugin.json";
    public static final String BOOTSTRAP_TASK_ID = "plugin-system-bootstrap";
    private static final int MAX_ASSET_BYTES = 10 * 1024 * 1024;

    public record PluginAsset(String contentType, byte[] bytes) {
    }

    private final PluginProperties properties;
    private final ApplicationContext applicationContext;
    private final @Nullable DataSource dataSource;
    private final @Nullable PlatformTransactionManager transactionManager;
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
    private final @Nullable SparkleMqService sparkleMqService;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final Map<String, ManagedPlugin> plugins = new ConcurrentHashMap<>();
    private final List<String> loadOrder = new ArrayList<>();

    public PluginManager(
            PluginProperties properties,
            ApplicationContext applicationContext,
            @Nullable DataSource dataSource,
            @Nullable PlatformTransactionManager transactionManager,
            @Nullable RedisTemplate<String, String> stringRedisTemplate,
            @Nullable RedisTemplate<String, Object> objectRedisTemplate,
            @Nullable RedisTemplate<String, Long> longRedisTemplate,
            TaskStatusService taskStatusService,
            @Nullable TaskScheduler taskScheduler,
            @Nullable RuleSnapshotCache ruleSnapshotCache,
            RuleProviderRegistry ruleProviderRegistry,
            ReadOnlyIpTagRegistry readOnlyIpTagRegistry,
            SwarmIngestionEventBus swarmIngestionEventBus
    ) {
        this(properties, applicationContext, dataSource, transactionManager,
                stringRedisTemplate, objectRedisTemplate, longRedisTemplate,
                taskStatusService, taskScheduler, ruleSnapshotCache,
                ruleProviderRegistry, readOnlyIpTagRegistry, swarmIngestionEventBus,
                null, new BtnAbilityRegistry(List.of()));
    }

    public PluginManager(
            PluginProperties properties,
            ApplicationContext applicationContext,
            @Nullable DataSource dataSource,
            @Nullable PlatformTransactionManager transactionManager,
            @Nullable RedisTemplate<String, String> stringRedisTemplate,
            @Nullable RedisTemplate<String, Object> objectRedisTemplate,
            @Nullable RedisTemplate<String, Long> longRedisTemplate,
            TaskStatusService taskStatusService,
            @Nullable TaskScheduler taskScheduler,
            @Nullable RuleSnapshotCache ruleSnapshotCache,
            RuleProviderRegistry ruleProviderRegistry,
            ReadOnlyIpTagRegistry readOnlyIpTagRegistry,
            SwarmIngestionEventBus swarmIngestionEventBus,
            @Nullable SparkleMqService sparkleMqService
    ) {
        this(properties, applicationContext, dataSource, transactionManager,
                stringRedisTemplate, objectRedisTemplate, longRedisTemplate,
                taskStatusService, taskScheduler, ruleSnapshotCache,
                ruleProviderRegistry, readOnlyIpTagRegistry, swarmIngestionEventBus,
                sparkleMqService, new BtnAbilityRegistry(List.of()));
    }

    @Autowired
    public PluginManager(
            PluginProperties properties,
            ApplicationContext applicationContext,
            @Autowired(required = false) @Nullable DataSource dataSource,
            @Autowired(required = false) @Nullable PlatformTransactionManager transactionManager,
            @Autowired(required = false) @Qualifier("stringStringRedisTemplate") @Nullable RedisTemplate<String, String> stringRedisTemplate,
            @Autowired(required = false) @Qualifier("stringObjectRedisTemplate") @Nullable RedisTemplate<String, Object> objectRedisTemplate,
            @Autowired(required = false) @Qualifier("stringLongRedisTemplate") @Nullable RedisTemplate<String, Long> longRedisTemplate,
            TaskStatusService taskStatusService,
            @Autowired(required = false) @Nullable TaskScheduler taskScheduler,
            @Autowired(required = false) @Nullable RuleSnapshotCache ruleSnapshotCache,
            RuleProviderRegistry ruleProviderRegistry,
            ReadOnlyIpTagRegistry readOnlyIpTagRegistry,
            SwarmIngestionEventBus swarmIngestionEventBus,
            @Autowired(required = false) @Nullable SparkleMqService sparkleMqService,
            @Autowired(required = false) @Nullable BtnAbilityRegistry btnAbilityRegistry
    ) {
        this.properties = properties;
        this.applicationContext = applicationContext;
        this.dataSource = dataSource;
        this.transactionManager = transactionManager;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectRedisTemplate = objectRedisTemplate;
        this.longRedisTemplate = longRedisTemplate;
        this.taskStatusService = taskStatusService;
        if (taskScheduler != null) {
            this.taskScheduler = taskScheduler;
        } else {
            SimpleAsyncTaskScheduler fallback = new SimpleAsyncTaskScheduler();
            fallback.setVirtualThreads(true);
            fallback.setThreadNamePrefix("sparkle-plugin-sched-");
            this.taskScheduler = fallback;
        }
        this.ruleSnapshotCache = ruleSnapshotCache;
        this.ruleProviderRegistry = ruleProviderRegistry;
        this.btnAbilityRegistry = btnAbilityRegistry != null ? btnAbilityRegistry : new BtnAbilityRegistry(List.of());
        this.readOnlyIpTagRegistry = readOnlyIpTagRegistry;
        this.swarmIngestionEventBus = swarmIngestionEventBus;
        this.sparkleMqService = sparkleMqService;

        if (this.taskStatusService != null) {
            this.taskStatusService.ensure(new TaskDefinition(
                    BOOTSTRAP_TASK_ID,
                    TaskGroup.STARTUP,
                    TaskKind.ASYNC,
                    "admin.tasks.items.plugin-system-bootstrap.name",
                    "admin.tasks.items.plugin-system-bootstrap.description",
                    TaskScheduleType.STARTUP,
                    "",
                    0L,
                    0L,
                    null,
                    properties.isEnabled()
            ));
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        loadAllPlugins();
    }

    public synchronized void loadAllPlugins() {
        var run = taskStatusService == null ? null : taskStatusService.begin(BOOTSTRAP_TASK_ID, "STARTUP");
        try {
            if (!properties.isEnabled()) {
                log.info("Sparkle3 plugin system is disabled by configuration.");
                if (run != null) {
                    run.skipped("Plugin system disabled");
                }
                return;
            }
            Path pluginsDir = properties.resolvedDirectory();
            Files.createDirectories(pluginsDir);
            List<Path> jarFiles;
            try (Stream<Path> stream = Files.list(pluginsDir)) {
                jarFiles = stream
                        .filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                        .sorted(Comparator.comparing(path -> path.getFileName().toString(), String.CASE_INSENSITIVE_ORDER))
                        .toList();
            }
            if (jarFiles.isEmpty()) {
                log.info("No plugin JARs found in {}", pluginsDir);
                if (run != null) {
                    run.skipped("No plugin JARs found in " + pluginsDir);
                }
                return;
            }
            int enabledCount = 0;
            int failedCount = 0;
            for (Path jarPath : jarFiles) {
                ManagedPlugin managed = loadPluginJar(jarPath);
                if (managed.getState() == PluginState.ENABLED) {
                    enabledCount++;
                } else if (managed.getState() == PluginState.FAILED) {
                    failedCount++;
                }
            }
            String summary = "Loaded " + jarFiles.size() + " plugin JAR(s): "
                    + enabledCount + " enabled, " + failedCount + " failed";
            log.info(summary);
            if (run != null) {
                if (failedCount > 0) {
                    run.failure(summary);
                } else {
                    run.success(summary);
                }
            }
        } catch (Exception e) {
            log.error("Failed to initialize Sparkle3 plugin system", e);
            if (run != null) {
                run.failure(e);
            }
        }
    }

    public synchronized ManagedPlugin loadPluginJar(Path jarPath) {
        Path normalizedJar = jarPath.toAbsolutePath().normalize();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        PluginDescriptor descriptor;
        try {
            descriptor = readDescriptor(normalizedJar);
            descriptor.validate();
        } catch (Exception e) {
            String fallbackId = sanitizeFallbackId(normalizedJar.getFileName().toString());
            PluginDescriptor failedDescriptor = new PluginDescriptor(
                    fallbackId,
                    normalizedJar.getFileName().toString(),
                    "unknown",
                    null,
                    null,
                    "",
                    null,
                    null,
                    List.of(),
                    null
            );
            ManagedPlugin failed = new ManagedPlugin(failedDescriptor, normalizedJar, now);
            failed.setState(PluginState.FAILED);
            failed.setErrorMessage("Invalid plugin descriptor: " + e.getMessage());
            plugins.put(fallbackId, failed);
            log.error("Failed to read plugin descriptor from {}: {}", normalizedJar, e.getMessage());
            return failed;
        }

        if (plugins.containsKey(descriptor.id())) {
            throw new IllegalStateException("Duplicate plugin id '" + descriptor.id() + "' in " + normalizedJar);
        }

        ManagedPlugin managed = new ManagedPlugin(descriptor, normalizedJar, now);
        plugins.put(descriptor.id(), managed);
        loadOrder.add(descriptor.id());

        PluginClassLoader classLoader = null;
        AnnotationConfigApplicationContext pluginSpringContext = null;
        try {
            URL jarUrl = normalizedJar.toUri().toURL();
            classLoader = new PluginClassLoader(descriptor.id(), jarUrl, getClass().getClassLoader());
            managed.setClassLoader(classLoader);
            managed.setHasUi(resolveUiAssetPath(classLoader, descriptor, descriptor.resolvedUiEntry()) != null);

            Class<?> rawMain = Class.forName(descriptor.mainClass(), true, classLoader);
            if (!SparklePlugin.class.isAssignableFrom(rawMain)) {
                throw new IllegalArgumentException(
                        "Main class " + descriptor.mainClass() + " does not implement SparklePlugin"
                );
            }

            Path pluginsDir = properties.resolvedDirectory();
            Path pluginDataDir = pluginsDir.resolve(descriptor.id()).normalize();
            DefaultPluginMqClient pluginMqClient = sparkleMqService == null
                    ? null
                    : new DefaultPluginMqClient(descriptor.id(), classLoader, sparkleMqService);
            managed.setMqClient(pluginMqClient);
            DefaultPluginContext context = new DefaultPluginContext(
                    descriptor,
                    pluginDataDir,
                    pluginsDir,
                    classLoader,
                    applicationContext,
                    dataSource,
                    transactionManager,
                    stringRedisTemplate,
                    objectRedisTemplate,
                    longRedisTemplate,
                    taskStatusService,
                    taskScheduler,
                    ruleSnapshotCache,
                    ruleProviderRegistry,
                    btnAbilityRegistry,
                    readOnlyIpTagRegistry,
                    swarmIngestionEventBus,
                    pluginMqClient,
                    managed
            );

            ClassLoader prevCl = Thread.currentThread().getContextClassLoader();
            Thread.currentThread().setContextClassLoader(classLoader);
            try {
                // Run declarative Flyway migrations before refreshing the plugin's Spring context so
                // plugin @Service/@PostConstruct beans can immediately query their tables.
                if (!descriptor.resolvedFlywayLocations().isEmpty() && dataSource != null) {
                    context.migrateDatabase(descriptor.resolvedFlywayLocations().toArray(String[]::new));
                }

                pluginSpringContext = createPluginSpringContext(descriptor, classLoader, rawMain, context);
                managed.setPluginApplicationContext(pluginSpringContext);
                context.setPluginApplicationContext(pluginSpringContext);

                SparklePlugin pluginInstance = (SparklePlugin) pluginSpringContext.getBean(rawMain);
                managed.setInstance(pluginInstance);

                autoRegisterPluginBeans(descriptor.id(), pluginSpringContext, context, managed);

                pluginInstance.onLoad(context);
                pluginInstance.onEnable(context);
            } finally {
                Thread.currentThread().setContextClassLoader(prevCl);
            }

            managed.setState(PluginState.ENABLED);
            log.info("Enabled plugin '{}' ({} v{}) with Spring child context ({} local bean(s))",
                    descriptor.id(), descriptor.name(), descriptor.version(),
                    pluginSpringContext.getBeanDefinitionCount());
            return managed;
        } catch (Throwable t) {
            log.error("Failed to load plugin '{}' from {}", descriptor.id(), normalizedJar, t);
            managed.setState(PluginState.FAILED);
            managed.setErrorMessage(t.getClass().getSimpleName() + ": " + t.getMessage());
            if (pluginSpringContext != null) {
                try {
                    pluginSpringContext.close();
                } catch (Throwable closeErr) {
                    log.debug("Error closing failed plugin Spring context '{}': {}", descriptor.id(), closeErr.getMessage());
                }
                managed.setPluginApplicationContext(null);
            }
            cleanupPluginRegistrations(descriptor.id());
            DefaultPluginMqClient mqClient = managed.getMqClient();
            if (mqClient != null) {
                mqClient.closeAllSubscriptions();
                managed.setMqClient(null);
            }
            if (classLoader != null) {
                try {
                    classLoader.close();
                } catch (IOException ignored) {
                }
                managed.setClassLoader(null);
            }
            return managed;
        }
    }

    private AnnotationConfigApplicationContext createPluginSpringContext(
            PluginDescriptor descriptor,
            PluginClassLoader classLoader,
            Class<?> rawMain,
            DefaultPluginContext context
    ) {
        AnnotationConfigApplicationContext pluginCtx = new AnnotationConfigApplicationContext();
        pluginCtx.setId("sparkle-plugin-" + descriptor.id());
        pluginCtx.setDisplayName("Sparkle3 Plugin Context [" + descriptor.id() + "]");
        pluginCtx.setClassLoader(classLoader);
        pluginCtx.setResourceLoader(new PathMatchingResourcePatternResolver(classLoader));

        ConfigurableApplicationContext parentCtx = null;
        if (applicationContext instanceof ConfigurableApplicationContext configurable
                && configurable.getBeanFactory() != null) {
            parentCtx = configurable;
            pluginCtx.setParent(parentCtx);
        }

        ConfigurableListableBeanFactory bf = pluginCtx.getBeanFactory();
        bf.registerSingleton("pluginContext", context);
        bf.registerSingleton("pluginDescriptor", descriptor);
        if (context.getMqClient() != null) {
            bf.registerSingleton("pluginMqClient", context.getMqClient());
        }

        registerFallbackSingleton(bf, parentCtx, "dataSource", DataSource.class, dataSource, false);
        registerFallbackSingleton(bf, parentCtx, "transactionManager", PlatformTransactionManager.class, transactionManager, false);
        registerFallbackSingleton(bf, parentCtx, "jdbcTemplate", JdbcTemplate.class, context.getJdbcTemplate(), false);
        registerFallbackSingleton(bf, parentCtx, "namedParameterJdbcTemplate", NamedParameterJdbcTemplate.class, context.getNamedParameterJdbcTemplate(), false);
        registerFallbackSingleton(bf, parentCtx, "transactionTemplate", TransactionTemplate.class, context.getTransactionTemplate(), false);
        registerFallbackSingleton(bf, parentCtx, "stringStringRedisTemplate", RedisTemplate.class, stringRedisTemplate, true);
        registerFallbackSingleton(bf, parentCtx, "stringObjectRedisTemplate", RedisTemplate.class, objectRedisTemplate, true);
        registerFallbackSingleton(bf, parentCtx, "stringLongRedisTemplate", RedisTemplate.class, longRedisTemplate, true);
        registerFallbackSingleton(bf, parentCtx, "taskStatusService", TaskStatusService.class, taskStatusService, false);
        registerFallbackSingleton(bf, parentCtx, "taskScheduler", TaskScheduler.class, taskScheduler, false);
        registerFallbackSingleton(bf, parentCtx, "ruleSnapshotCache", RuleSnapshotCache.class, ruleSnapshotCache, false);

        if (hasTransactionManager(parentCtx)) {
            pluginCtx.register(PluginTransactionManagementConfiguration.class);
        }
        if (taskScheduler != null) {
            pluginCtx.register(PluginSchedulingConfiguration.class);
        }

        pluginCtx.register(rawMain);
        List<String> scanPackages = descriptor.resolvedScanPackages();
        if (!scanPackages.isEmpty()) {
            pluginCtx.scan(scanPackages.toArray(String[]::new));
        }

        pluginCtx.refresh();
        return pluginCtx;
    }

    private boolean hasTransactionManager(@Nullable ConfigurableApplicationContext parentCtx) {
        if (transactionManager != null) {
            return true;
        }
        return parentCtx != null
                && parentCtx.getBeanNamesForType(PlatformTransactionManager.class, true, false).length > 0;
    }

    private static void registerFallbackSingleton(
            ConfigurableListableBeanFactory bf,
            @Nullable ConfigurableApplicationContext parentCtx,
            String beanName,
            Class<?> type,
            @Nullable Object instance,
            boolean checkNameOnly
    ) {
        if (instance == null) {
            return;
        }
        if (parentCtx != null) {
            if (parentCtx.containsBean(beanName)) {
                return;
            }
            if (!checkNameOnly && parentCtx.getBeanNamesForType(type, true, false).length > 0) {
                return;
            }
        }
        bf.registerSingleton(beanName, instance);
    }

    private void autoRegisterPluginBeans(
            String pluginId,
            AnnotationConfigApplicationContext pluginCtx,
            DefaultPluginContext context,
            ManagedPlugin managed
    ) {
        pluginCtx.getBeansOfType(IPDenyListRuleProvider.class, false, false)
                .values()
                .forEach(context::registerDenyListProvider);
        pluginCtx.getBeansOfType(IPAllowListRuleProvider.class, false, false)
                .values()
                .forEach(context::registerAllowListProvider);
        pluginCtx.getBeansOfType(IPPermissiveListRuleProvider.class, false, false)
                .values()
                .forEach(context::registerPermissiveListProvider);
        pluginCtx.getBeansOfType(ReadOnlyIpTagProvider.class, false, false)
                .values()
                .forEach(context::registerReadOnlyIpTagProvider);
        pluginCtx.getBeansOfType(SwarmIngestionListener.class, false, false)
                .values()
                .forEach(context::registerSwarmIngestionListener);

        Map<String, PluginAdminHttpHandler> handlers =
                pluginCtx.getBeansOfType(PluginAdminHttpHandler.class, false, false);
        if (!handlers.isEmpty() && managed.getHttpHandler() == null) {
            if (handlers.size() > 1) {
                log.warn("Plugin '{}' defines {} PluginAdminHttpHandler beans; using the first bean '{}'",
                        pluginId, handlers.size(), handlers.keySet().iterator().next());
            }
            context.registerAdminHttpHandler(handlers.values().iterator().next());
        }

        pluginCtx.getBeansOfType(SparkleBtnAbility.class, false, false)
                .values()
                .forEach(ability -> {
                    try {
                        context.registerBtnAbility(ability);
                    } catch (IllegalArgumentException e) {
                        log.warn("Rejected BTN ability '{}' from plugin '{}': {}",
                                ability.getConfigKey(), pluginId, e.getMessage());
                    }
                });

        Map<String, PluginPingHttpHandler> pingHandlers =
                pluginCtx.getBeansOfType(PluginPingHttpHandler.class, false, false);
        if (!pingHandlers.isEmpty() && managed.getPingHttpHandler() == null) {
            if (pingHandlers.size() > 1) {
                log.warn("Plugin '{}' defines {} PluginPingHttpHandler beans; using the first bean '{}'",
                        pluginId, pingHandlers.size(), pingHandlers.keySet().iterator().next());
            }
            context.registerPingHttpHandler(pingHandlers.values().iterator().next());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class PluginTransactionManagementConfiguration {
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    static class PluginSchedulingConfiguration {
    }

    @PreDestroy
    public synchronized void shutdownAll() {
        List<String> reversed = new ArrayList<>(loadOrder);
        java.util.Collections.reverse(reversed);
        for (String pluginId : reversed) {
            ManagedPlugin managed = plugins.get(pluginId);
            if (managed == null) {
                continue;
            }
            disablePlugin(managed);
        }
    }

    public synchronized void disablePlugin(String pluginId) {
        ManagedPlugin managed = plugins.get(pluginId);
        if (managed != null) {
            disablePlugin(managed);
        }
    }

    private void disablePlugin(ManagedPlugin managed) {
        String id = managed.getDescriptor().id();
        SparklePlugin instance = managed.getInstance();
        PluginClassLoader cl = managed.getClassLoader();
        ConfigurableApplicationContext pluginCtx = managed.getPluginApplicationContext();
        ClassLoader prevCl = Thread.currentThread().getContextClassLoader();
        if (cl != null) {
            Thread.currentThread().setContextClassLoader(cl);
        }
        try {
            if (instance != null && managed.getState() == PluginState.ENABLED) {
                try {
                    instance.onDisable();
                } catch (Throwable t) {
                    log.warn("Error while disabling plugin '{}': {}", id, t.getMessage(), t);
                }
            }
            if (pluginCtx != null) {
                try {
                    pluginCtx.close();
                } catch (Throwable t) {
                    log.warn("Error while closing Spring context for plugin '{}': {}", id, t.getMessage(), t);
                }
                managed.setPluginApplicationContext(null);
            }
        } finally {
            Thread.currentThread().setContextClassLoader(prevCl);
        }
        cleanupPluginRegistrations(id);
        DefaultPluginMqClient mqClient = managed.getMqClient();
        if (mqClient != null) {
            mqClient.closeAllSubscriptions();
            managed.setMqClient(null);
        }
        managed.setMenuItems(List.of());
        managed.setHttpHandler(null);
        managed.setPingHttpHandler(null);
        if (managed.getState() != PluginState.FAILED) {
            managed.setState(PluginState.DISABLED);
        }
        if (cl != null) {
            try {
                cl.close();
            } catch (IOException ignored) {
            }
            managed.setClassLoader(null);
        }
    }

    private void cleanupPluginRegistrations(String pluginId) {
        ruleProviderRegistry.unregisterPlugin(pluginId);
        btnAbilityRegistry.unregisterPlugin(pluginId);
        readOnlyIpTagRegistry.unregisterPlugin(pluginId);
        swarmIngestionEventBus.unregisterPlugin(pluginId);
        if (ruleSnapshotCache != null) {
            ruleSnapshotCache.evictAll();
        }
    }

    public boolean isEnabled() {
        return properties.isEnabled();
    }

    public Path getPluginsDirectory() {
        return properties.resolvedDirectory();
    }

    public List<ManagedPlugin> listPlugins() {
        return plugins.values().stream()
                .sorted(Comparator.comparing(p -> p.getDescriptor().id()))
                .toList();
    }

    public Optional<ManagedPlugin> getPlugin(String pluginId) {
        if (pluginId == null || pluginId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(plugins.get(pluginId));
    }

    public Optional<PluginAsset> readPluginAsset(String pluginId, String rawRelativePath) {
        ManagedPlugin managed = plugins.get(pluginId);
        if (managed == null || managed.getState() != PluginState.ENABLED || managed.getClassLoader() == null) {
            return Optional.empty();
        }
        String sanitized = sanitizeRelativeAssetPath(rawRelativePath, managed.getDescriptor().resolvedUiEntry());
        if (sanitized == null) {
            return Optional.empty();
        }
        String resourcePath = resolveUiAssetPath(managed.getClassLoader(), managed.getDescriptor(), sanitized);
        if (resourcePath == null) {
            return Optional.empty();
        }
        try (InputStream in = managed.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                return Optional.empty();
            }
            byte[] data = in.readNBytes(MAX_ASSET_BYTES + 1);
            if (data.length > MAX_ASSET_BYTES) {
                log.warn("Plugin '{}' asset '{}' exceeded max size limit", pluginId, resourcePath);
                return Optional.empty();
            }
            return Optional.of(new PluginAsset(detectContentType(sanitized), data));
        } catch (IOException e) {
            log.warn("Failed to read asset '{}' for plugin '{}': {}", resourcePath, pluginId, e.getMessage());
            return Optional.empty();
        }
    }

    private @Nullable String resolveUiAssetPath(PluginClassLoader cl, PluginDescriptor descriptor, String relativePath) {
        String scoped = "plugin-ui/" + descriptor.id() + "/" + relativePath;
        if (cl.getResource(scoped) != null) {
            return scoped;
        }
        String generic = "plugin-ui/" + relativePath;
        if (cl.getResource(generic) != null) {
            return generic;
        }
        return null;
    }

    static @Nullable String sanitizeRelativeAssetPath(@Nullable String rawPath, String defaultEntry) {
        String path = (rawPath == null || rawPath.isBlank() || "/".equals(rawPath)) ? defaultEntry : rawPath;
        path = path.replace('\\', '/');
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        if (path.isEmpty()) {
            path = defaultEntry;
        }
        for (String segment : path.split("/")) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return null;
            }
        }
        return path;
    }

    private static String detectContentType(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html;charset=UTF-8";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript;charset=UTF-8";
        if (lower.endsWith(".css")) return "text/css;charset=UTF-8";
        if (lower.endsWith(".json")) return "application/json;charset=UTF-8";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ico")) return "image/x-icon";
        return "application/octet-stream";
    }

    private PluginDescriptor readDescriptor(Path jarPath) throws IOException {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry entry = jar.getJarEntry(DESCRIPTOR_PATH);
            if (entry == null) {
                throw new IllegalArgumentException("Missing " + DESCRIPTOR_PATH + " in " + jarPath.getFileName());
            }
            try (InputStream in = jar.getInputStream(entry)) {
                return objectMapper.readValue(in, PluginDescriptor.class);
            }
        }
    }

    private static String sanitizeFallbackId(String fileName) {
        String base = fileName.replaceAll("\\.jar$", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9-]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.length() < 3) {
            base = "plugin-" + Integer.toHexString(fileName.hashCode());
        }
        return base.length() > 64 ? base.substring(0, 64) : base;
    }
}
