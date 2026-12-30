package com.ghostchu.btn.sparkle.plugin.api;

import com.ghostchu.btn.sparkle.plugin.api.mq.PluginMqClient;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleSnapshotCache;
import com.ghostchu.btn.sparkle.service.btnability.SparkleBtnAbility;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.List;

/**
 * Runtime context supplied to a {@link SparklePlugin} during loading and activation.
 * Exposes Sparkle3's Spring beans, database, Flyway, Redis, scheduler, task monitoring,
 * and plugin extension registries.
 */
public interface PluginContext {
    PluginDescriptor getDescriptor();

    Path getDataDirectory();

    Path getPluginsDirectory();

    ClassLoader getPluginClassLoader();

    /**
     * Returns the plugin's own child {@link ApplicationContext} when initialized (which delegates
     * to Sparkle3's root context as its parent), or Sparkle3's root {@link ApplicationContext}
     * before the child context is active.
     */
    ApplicationContext getApplicationContext();

    /**
     * Returns the plugin's isolated Spring child {@link ConfigurableApplicationContext}, if created.
     */
    @Nullable
    ConfigurableApplicationContext getPluginApplicationContext();

    /**
     * Returns Sparkle3 host's root {@link ApplicationContext}.
     */
    ApplicationContext getParentApplicationContext();

    <T> T getBean(Class<T> type);

    <T> T getBean(String name, Class<T> type);

    @Nullable
    <T> T getBeanOrNull(Class<T> type);

    DataSource getDataSource();

    JdbcTemplate getJdbcTemplate();

    NamedParameterJdbcTemplate getNamedParameterJdbcTemplate();

    TransactionTemplate getTransactionTemplate();

    @Nullable
    RedisTemplate<String, String> getStringRedisTemplate();

    @Nullable
    RedisTemplate<String, Object> getObjectRedisTemplate();

    @Nullable
    RedisTemplate<String, Long> getLongRedisTemplate();

    /**
     * Returns a namespaced Redis key prefixed with {@code sparkle:plugin:<pluginId>:}.
     */
    String redisKey(String suffix);

    /**
     * Runs an isolated Flyway migration using the plugin's own schema history table
     * ({@code flyway_schema_history_plugin_<id>}) and classloader.
     */
    FlywayMigrationResult migrateDatabase(String... locations);

    TaskStatusService getTaskStatusService();

    TaskScheduler getTaskScheduler();

    @Nullable
    RuleSnapshotCache getRuleSnapshotCache();

    void evictRuleSnapshots();

    void registerDenyListProvider(IPDenyListRuleProvider provider);

    void registerAllowListProvider(IPAllowListRuleProvider provider);

    void registerPermissiveListProvider(IPPermissiveListRuleProvider provider);

    void registerReadOnlyIpTagProvider(ReadOnlyIpTagProvider provider);

    void registerSwarmIngestionListener(SwarmIngestionListener listener);

    void registerAdminMenu(List<PluginMenuItem> items);

    void registerAdminHttpHandler(PluginAdminHttpHandler handler);

    void registerBtnAbility(SparkleBtnAbility ability);

    void registerPingHttpHandler(PluginPingHttpHandler handler);

    /**
     * Returns the plugin-scoped Apache RocketMQ client for non-blocking queue processing.
     */
    @Nullable
    PluginMqClient getMqClient();

    Logger getLogger();
}
