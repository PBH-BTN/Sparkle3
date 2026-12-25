package com.ghostchu.btn.sparkle.plugin.runtime;

import com.ghostchu.btn.sparkle.plugin.api.FlywayMigrationResult;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.database.postgresql.PostgreSQLConfigurationExtension;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.zip.CRC32;

/**
 * Executes Flyway schema migrations for a plugin using an isolated history table
 * ({@code flyway_schema_history_plugin_<id>}) and the plugin's own ClassLoader.
 */
@Slf4j
public final class PluginFlywayRunner {
    private static final long LOCK_PREFIX = 0x5350_4C47_0000_0000L; // "SPLG" namespace

    private PluginFlywayRunner() {
    }

    public static String historyTableName(String pluginId) {
        String sanitized = pluginId.toLowerCase().replace('-', '_').replaceAll("[^a-z0-9_]", "_");
        String table = "flyway_schema_history_plugin_" + sanitized;
        if (table.length() > 63) {
            table = table.substring(0, 63);
        }
        return table;
    }

    public static FlywayMigrationResult migrate(
            String pluginId,
            DataSource dataSource,
            ClassLoader pluginClassLoader,
            String... locations
    ) {
        if (locations == null || locations.length == 0) {
            return new FlywayMigrationResult(0, null, historyTableName(pluginId));
        }
        String historyTable = historyTableName(pluginId);
        FluentConfiguration config = Flyway.configure(pluginClassLoader)
                .dataSource(dataSource)
                .locations(locations)
                .table(historyTable)
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .validateOnMigrate(true)
                .placeholderReplacement(false)
                .cleanDisabled(true)
                .connectRetries(10)
                .connectRetriesInterval(2);

        PostgreSQLConfigurationExtension pgExt = config.getPluginRegister()
                .getExact(PostgreSQLConfigurationExtension.class);
        if (pgExt != null) {
            pgExt.setTransactionalLock(false);
        }

        Flyway flyway = config.load();
        long advisoryLockKey = computeLockKey(pluginId);
        boolean locked = false;
        Connection lockConnection = null;
        try {
            lockConnection = dataSource.getConnection();
            if (isPostgreSql(lockConnection)) {
                try (PreparedStatement ps = lockConnection.prepareStatement("SELECT pg_advisory_lock(?)")) {
                    ps.setLong(1, advisoryLockKey);
                    ps.execute();
                    locked = true;
                }
            }
            var result = flyway.migrate();
            log.info("Plugin '{}' Flyway migration completed on table '{}': {} migration(s), target={}",
                    pluginId, historyTable, result.migrationsExecuted, result.targetSchemaVersion);
            return new FlywayMigrationResult(
                    result.migrationsExecuted,
                    result.targetSchemaVersion,
                    historyTable
            );
        } catch (Exception e) {
            throw new IllegalStateException("Flyway migration failed for plugin '" + pluginId + "': " + e.getMessage(), e);
        } finally {
            if (locked && lockConnection != null) {
                try (PreparedStatement ps = lockConnection.prepareStatement("SELECT pg_advisory_unlock(?)")) {
                    ps.setLong(1, advisoryLockKey);
                    ps.execute();
                } catch (Exception unlockErr) {
                    log.warn("Failed to release advisory lock for plugin '{}': {}", pluginId, unlockErr.getMessage());
                }
            }
            if (lockConnection != null) {
                try {
                    lockConnection.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static long computeLockKey(String pluginId) {
        CRC32 crc = new CRC32();
        crc.update(pluginId.getBytes(StandardCharsets.UTF_8));
        return LOCK_PREFIX | (crc.getValue() & 0xFFFF_FFFFL);
    }

    private static boolean isPostgreSql(Connection connection) {
        try {
            String product = connection.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase().contains("postgresql");
        } catch (Exception ignored) {
            return false;
        }
    }
}
