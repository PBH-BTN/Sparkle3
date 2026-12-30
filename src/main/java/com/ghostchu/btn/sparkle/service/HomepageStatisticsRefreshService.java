package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.AdminResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.ConfigUpdate;
import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.ModuleConfig;
import com.ghostchu.btn.sparkle.controller.admin.dto.HomepageStatisticsModels.ModuleStatus;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.impl.StatisticsRefreshServiceImpl;
import com.ghostchu.btn.sparkle.service.tasks.MonitoredScheduledTask;
import com.ghostchu.btn.sparkle.service.tasks.TaskDefinition;
import com.ghostchu.btn.sparkle.service.tasks.TaskGroup;
import com.ghostchu.btn.sparkle.service.tasks.TaskKind;
import com.ghostchu.btn.sparkle.service.tasks.TaskManualExecutionService;
import com.ghostchu.btn.sparkle.service.tasks.TaskScheduleType;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
@Slf4j
public class HomepageStatisticsRefreshService {
    private static final Duration CONFIG_CACHE_TTL = Duration.ofSeconds(5);
    private static final String CONFIG_PREFIX = "sparkle.homepage-statistics-refresh.modules.";

    private final StatisticsRefreshServiceImpl statisticsRefreshService;
    private final HomeStatisticsService homeStatisticsService;
    private final HomepageIpFlagService ipFlagService;
    private final HomepageBanTrendService banTrendService;
    private final DatabaseConfigService databaseConfigService;
    private final TaskStatusService taskStatusService;
    private final TaskScheduler taskScheduler;
    private final ConcurrentMap<String, AtomicBoolean> running = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, ModuleRunState> runStates = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();
    private final Map<String, String> signatures = new ConcurrentHashMap<>();
    private volatile List<ModuleConfig> cachedConfig;
    private volatile long configExpiresAt;

    public HomepageStatisticsRefreshService(
            StatisticsRefreshServiceImpl statisticsRefreshService,
            HomeStatisticsService homeStatisticsService,
            HomepageIpFlagService ipFlagService,
            HomepageBanTrendService banTrendService,
            DatabaseConfigService databaseConfigService,
            TaskStatusService taskStatusService,
            TaskManualExecutionService taskManualExecutionService,
            @Qualifier("taskScheduler") TaskScheduler taskScheduler
    ) {
        this.statisticsRefreshService = statisticsRefreshService;
        this.homeStatisticsService = homeStatisticsService;
        this.ipFlagService = ipFlagService;
        this.banTrendService = banTrendService;
        this.databaseConfigService = databaseConfigService;
        this.taskStatusService = taskStatusService;
        this.taskScheduler = taskScheduler;
        for (Module module : Module.values()) {
            running.put(module.id(), new AtomicBoolean());
            taskStatusService.configure(homepageTaskDefinition(
                    module,
                    module.defaultCron(),
                    true
            ));
            taskManualExecutionService.registerRunner(
                    homepageTaskId(module),
                    () -> requestManualTaskRefresh(module)
            );
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    @MonitoredScheduledTask(
            id = "homepage-statistics-schedule-startup",
            group = TaskGroup.STARTUP,
            nameKey = "admin.tasks.items.homepage-statistics-schedule-startup.name",
            descriptionKey = "admin.tasks.items.homepage-statistics-schedule-startup.description",
            scheduleType = TaskScheduleType.STARTUP
    )
    public void initialize() {
        refreshSchedules();
    }

    @PreDestroy
    public synchronized void shutdown() {
        for (String moduleId : new ArrayList<>(futures.keySet())) {
            cancel(moduleId);
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    @MonitoredScheduledTask(
            id = "homepage-statistics-dispatch",
            group = TaskGroup.STATISTICS,
            nameKey = "admin.tasks.items.homepage-statistics-dispatch.name",
            descriptionKey = "admin.tasks.items.homepage-statistics-dispatch.description",
            scheduleType = TaskScheduleType.FIXED_DELAY,
            intervalMillis = 60_000,
            initialDelayMillis = 60_000
    )
    public void runScheduledRefreshes() {
        refreshSchedules();
    }

    public synchronized void refreshSchedules() {
        for (ModuleConfig config : getConfig()) {
            Module module = Module.BY_ID.get(config.module());
            if (module == null) {
                continue;
            }
            String cron = AnalyseModuleCron.normalize(config.schedule());
            boolean scheduleEnabled = config.enabled() && !AnalyseModuleCron.isDisabled(cron);
            taskStatusService.configure(homepageTaskDefinition(
                    module,
                    cron,
                    scheduleEnabled
            ));
            if (!scheduleEnabled) {
                cancel(module.id());
                continue;
            }
            if (cron.equals(signatures.get(module.id())) && futures.containsKey(module.id())) {
                continue;
            }
            cancel(module.id());
            try {
                CronTrigger trigger = new CronTrigger(cron);
                ScheduledFuture<?> future = taskScheduler.schedule(
                        () -> triggerScheduledRefresh(module),
                        trigger
                );
                if (future != null) {
                    futures.put(module.id(), future);
                    signatures.put(module.id(), cron);
                    log.info("Scheduled homepage statistics module {} with cron '{}'",
                            module.id(), cron);
                }
            } catch (IllegalArgumentException exception) {
                signatures.remove(module.id());
                taskStatusService.configurationError(
                        homepageTaskId(module),
                        exception.getMessage()
                );
                log.error("Invalid cron '{}' for homepage statistics module {}",
                        cron, module.id(), exception);
            }
        }
    }

    private void triggerScheduledRefresh(Module module) {
        ModuleConfig config = getConfig().stream()
                .filter(item -> item.module().equals(module.id()))
                .findFirst()
                .orElse(null);
        if (config == null || !config.enabled() || AnalyseModuleCron.isDisabled(config.schedule())) {
            return;
        }
        startRefresh(module, config, "SCHEDULED", null);
    }

    private void cancel(String moduleId) {
        ScheduledFuture<?> future = futures.remove(moduleId);
        signatures.remove(moduleId);
        if (future != null) {
            future.cancel(false);
            log.info("Cancelled homepage statistics schedule {}", moduleId);
        }
    }

    public @NotNull Map<String, Boolean> enabledModules() {
        Map<String, Boolean> modules = new LinkedHashMap<>();
        for (ModuleConfig config : getConfig()) {
            modules.put(config.module(), config.enabled());
        }
        return Map.copyOf(modules);
    }

    public boolean isIpFlagsEnabled() {
        return getConfig().stream().anyMatch(config -> Module.IP_FLAGS.id().equals(config.module())
                && config.enabled());
    }

    public boolean isBanTrendsEnabled() {
        return getConfig().stream().anyMatch(config -> Module.BAN_TRENDS.id().equals(config.module())
                && config.enabled());
    }

    public @NotNull AdminResponse getStatus() {
        List<ModuleStatus> modules = getConfig().stream()
                .map(this::toStatus)
                .toList();
        return new AdminResponse(modules, OffsetDateTime.now());
    }

    @Transactional
    public @NotNull AdminResponse updateConfig(
            @NotNull ConfigUpdate update,
            @Nullable Long operatorId
    ) throws BusinessException {
        if (update == null || update.modules() == null || update.modules().isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "At least one module is required");
        }

        Map<String, ModuleConfig> merged = new LinkedHashMap<>();
        for (ModuleConfig config : getConfig()) {
            merged.put(config.module(), config);
        }
        List<ModuleConfig> normalizedUpdates = new ArrayList<>(update.modules().size());
        for (ModuleConfig config : update.modules()) {
            if (config == null) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "Homepage statistics module config is required");
            }
            Module module = Module.byId(config.module());
            String cron = AnalyseModuleCron.normalize(config.schedule());
            if (!AnalyseModuleCron.isDisabled(cron)) {
                try {
                    CronExpression.parse(cron);
                } catch (IllegalArgumentException exception) {
                    throw new BusinessException(
                            HttpStatus.BAD_REQUEST,
                            "Invalid cron expression for " + module.id() + ": " + exception.getMessage()
                    );
                }
            }
            ModuleConfig normalized = new ModuleConfig(module.id(), config.enabled(), cron);
            merged.put(module.id(), normalized);
            normalizedUpdates.add(normalized);
        }

        for (ModuleConfig config : normalizedUpdates.stream()
                .sorted(java.util.Comparator.comparing(ModuleConfig::module)).toList()) {
            updateConfigValue(config, operatorId);
        }

        cachedConfig = List.copyOf(merged.values());
        configExpiresAt = System.currentTimeMillis() + CONFIG_CACHE_TTL.toMillis();
        refreshSchedules();
        return getStatus();
    }

    public @NotNull AdminResponse requestRefresh(
            @Nullable String requestedModule,
            @Nullable Long operatorId
    ) throws BusinessException {
        if (requestedModule == null
                || requestedModule.isBlank()
                || "all".equalsIgnoreCase(requestedModule.trim())) {
            for (ModuleConfig config : getConfig()) {
                Module module = Module.byId(config.module());
                startRefresh(module, config, "MANUAL", operatorId);
            }
            return getStatus();
        }

        Module module = Module.byId(requestedModule.trim());
        ModuleConfig config = getConfig().stream()
                .filter(item -> item.module().equals(module.id()))
                .findFirst()
                .orElseThrow();
        if (module == Module.IP_FLAGS && !config.enabled()) {
            throw new BusinessException(HttpStatus.CONFLICT, "IP flag statistics are disabled");
        }
        startRefresh(module, config, "MANUAL", operatorId);
        return getStatus();
    }

    private void requestManualTaskRefresh(Module module) {
        try {
            requestRefresh(module.id(), null);
        } catch (BusinessException exception) {
            throw new IllegalStateException(
                    "Unable to refresh homepage statistics module " + module.id(),
                    exception
            );
        }
    }

    private void updateConfigValue(ModuleConfig config, @Nullable Long operatorId)
            throws BusinessException {
        databaseConfigService.update(
                CONFIG_PREFIX + config.module() + ".enabled",
                String.valueOf(config.enabled()),
                operatorId
        );
        databaseConfigService.update(
                CONFIG_PREFIX + config.module() + ".schedule",
                config.schedule(),
                operatorId
        );
    }

    private boolean startRefresh(
            Module module,
            ModuleConfig config,
            String trigger,
            @Nullable Long operatorId
    ) {
        if (module == Module.IP_FLAGS && !config.enabled()) {
            return false;
        }
        AtomicBoolean moduleRunning = running.get(module.id());
        if (!moduleRunning.compareAndSet(false, true)) {
            return false;
        }

        OffsetDateTime startedAt = OffsetDateTime.now();
        runStates.put(module.id(), new ModuleRunState(
                startedAt,
                null,
                0,
                trigger,
                operatorId,
                null
        ));
        String cron = AnalyseModuleCron.normalize(config.schedule());
        taskStatusService.configure(homepageTaskDefinition(
                module,
                cron,
                config.enabled() && !AnalyseModuleCron.isDisabled(cron)
        ));

        log.info("Starting homepage statistics refresh for {} ({}, operator {})",
                module.id(), trigger, operatorId);
        Thread.startVirtualThread(() -> {
            TaskStatusService.TaskExecution execution = taskStatusService.begin(
                    homepageTaskId(module),
                    trigger
            );
            long startedNanos = System.nanoTime();
            try {
                boolean refreshed = execute(module);
                long durationMs = Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
                runStates.put(module.id(), new ModuleRunState(
                        startedAt,
                        OffsetDateTime.now(),
                        durationMs,
                        trigger,
                        operatorId,
                        null
                ));
                if (refreshed) {
                    execution.success("Refreshed homepage statistics module " + module.id());
                    log.info("Refreshed homepage statistics module {} in {}ms", module.id(), durationMs);
                } else {
                    execution.skipped("No pending IP flag statistics");
                }
            } catch (Exception exception) {
                long durationMs = Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
                String message = exception.getMessage() == null
                        ? exception.getClass().getSimpleName()
                        : exception.getMessage();
                runStates.put(module.id(), new ModuleRunState(
                        startedAt,
                        OffsetDateTime.now(),
                        durationMs,
                        trigger,
                        operatorId,
                        message
                ));
                execution.failure(exception);
                log.error("Unable to refresh homepage statistics module {}", module.id(), exception);
            } finally {
                moduleRunning.set(false);
            }
        });
        return true;
    }

    private boolean execute(Module module) throws Exception {
        switch (module) {
            case BAN_HISTORY -> statisticsRefreshService.onBanCountRefresh();
            case ACTIVE_APPS -> statisticsRefreshService.onUserAppUpdate();
            case SWARM_TRACKER -> statisticsRefreshService.onSwarmTracker();
            case TORRENTS -> statisticsRefreshService.onTorrentUpdate();
            case NETWORK_CHARTS -> homeStatisticsService.refreshNetworkStatistics();
            case COMPANION_CHARTS -> homeStatisticsService.refreshCompanionStatistics();
            case IP_FLAGS -> {
                return ipFlagService.publish();
            }
            case BAN_TRENDS -> banTrendService.refreshCache();
        }
        return true;
    }

    private @NotNull List<ModuleConfig> getConfig() {
        long now = System.currentTimeMillis();
        if (cachedConfig != null && now < configExpiresAt) {
            return cachedConfig;
        }
        synchronized (this) {
            if (cachedConfig != null && now < configExpiresAt) {
                return cachedConfig;
            }
            cachedConfig = loadConfig();
            configExpiresAt = now + CONFIG_CACHE_TTL.toMillis();
            return cachedConfig;
        }
    }

    private @NotNull List<ModuleConfig> loadConfig() {
        List<String> keys = new ArrayList<>();
        for (Module module : Module.values()) {
            keys.add(configKey(module, "enabled"));
            keys.add(configKey(module, "schedule"));
            keys.add(configKey(module, "refresh-interval-minutes"));
        }
        try {
            Map<String, String> values = databaseConfigService.getRawValues(keys);
            List<ModuleConfig> configs = new ArrayList<>();
            for (Module module : Module.values()) {
                boolean enabled = parseBoolean(
                        values.get(configKey(module, "enabled")),
                        true
                );
                String scheduleValue = values.get(configKey(module, "schedule"));
                String cron;
                if (scheduleValue != null && !scheduleValue.isBlank()) {
                    cron = AnalyseModuleCron.normalize(scheduleValue);
                } else {
                    Integer legacyMinutes = parseLegacyInterval(
                            values.get(configKey(module, "refresh-interval-minutes"))
                    );
                    cron = legacyMinutes != null
                            ? legacyIntervalToCron(legacyMinutes, module.defaultCron())
                            : module.defaultCron();
                }
                configs.add(new ModuleConfig(module.id(), enabled, cron));
            }
            return List.copyOf(configs);
        } catch (Exception exception) {
            log.warn("Unable to load homepage statistics refresh config: {}",
                    exception.getMessage());
            return cachedConfig == null
                    ? defaults()
                    : cachedConfig;
        }
    }

    private List<ModuleConfig> defaults() {
        return java.util.Arrays.stream(Module.values())
                .map(module -> new ModuleConfig(
                        module.id(),
                        true,
                        module.defaultCron()
                ))
                .toList();
    }

    private ModuleStatus toStatus(ModuleConfig config) {
        ModuleRunState state = runStates.get(config.module());
        AtomicBoolean moduleRunning = running.get(config.module());
        String cron = AnalyseModuleCron.normalize(config.schedule());
        OffsetDateTime nextRefreshAt = computeNextRun(config.enabled(), cron);
        return new ModuleStatus(
                config.module(),
                config.enabled(),
                cron,
                moduleRunning != null && moduleRunning.get(),
                state == null ? null : state.startedAt(),
                state == null ? null : state.finishedAt(),
                nextRefreshAt,
                state == null ? 0 : state.durationMs(),
                state == null ? null : state.trigger(),
                state == null ? null : state.triggeredBy(),
                state == null ? null : state.error()
        );
    }

    private @Nullable OffsetDateTime computeNextRun(boolean enabled, String cron) {
        if (!enabled || AnalyseModuleCron.isDisabled(cron)) {
            return null;
        }
        try {
            ZonedDateTime next = CronExpression.parse(cron).next(ZonedDateTime.now());
            return next == null ? null : next.withZoneSameInstant(ZoneOffset.UTC).toOffsetDateTime();
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private String configKey(Module module, String suffix) {
        return CONFIG_PREFIX + module.id() + "." + suffix;
    }

    private TaskDefinition homepageTaskDefinition(
            Module module,
            String cron,
            boolean enabled
    ) {
        return TaskDefinition.cron(
                homepageTaskId(module),
                TaskGroup.STATISTICS,
                TaskKind.ASYNC,
                "admin.homepageStatistics.modules." + module.id() + ".name",
                "admin.homepageStatistics.modules." + module.id() + ".description",
                cron,
                enabled
        );
    }

    private String homepageTaskId(Module module) {
        return "homepage-statistics-" + module.id();
    }

    private boolean parseBoolean(String value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        return Boolean.parseBoolean(value);
    }

    private @Nullable Integer parseLegacyInterval(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed >= 1 && parsed <= 10_080 ? parsed : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    static String legacyIntervalToCron(int minutes, String fallbackCron) {
        if (minutes == 1) {
            return "0 * * * * *";
        }
        if (minutes >= 2 && minutes <= 59) {
            return "0 */" + minutes + " * * * *";
        }
        if (minutes % 60 == 0) {
            int hours = minutes / 60;
            if (hours >= 1 && hours <= 23) {
                return hours == 1 ? "0 0 * * * *" : "0 0 */" + hours + " * * *";
            }
        }
        return fallbackCron;
    }

    private record ModuleRunState(
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt,
            long durationMs,
            String trigger,
            Long triggeredBy,
            String error
    ) {
    }

    private enum Module {
        BAN_HISTORY("ban-history", "0 */10 * * * *"),
        ACTIVE_APPS("active-apps", "0 */30 * * * *"),
        SWARM_TRACKER("swarm-tracker", "0 */20 * * * *"),
        TORRENTS("torrents", "0 */40 * * * *"),
        NETWORK_CHARTS("network-charts", "0 */5 * * * *"),
        COMPANION_CHARTS("companion-charts", "0 */5 * * * *"),
        IP_FLAGS("ip-flags", "0 * * * * *"),
        BAN_TRENDS("ban-trends", "0 */10 * * * *");

        private static final Map<String, Module> BY_ID = java.util.Arrays.stream(values())
                .collect(java.util.stream.Collectors.toMap(
                        Module::id,
                        module -> module,
                        (first, ignored) -> first,
                        LinkedHashMap::new
                ));

        private final String id;
        private final String defaultCron;

        Module(String id, String defaultCron) {
            this.id = id;
            this.defaultCron = defaultCron;
        }

        public String id() {
            return id;
        }

        public String defaultCron() {
            return defaultCron;
        }

        public static Module byId(String id) throws BusinessException {
            Module module = BY_ID.get(id);
            if (module == null) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "Unknown homepage statistics module: " + id);
            }
            return module;
        }
    }
}
