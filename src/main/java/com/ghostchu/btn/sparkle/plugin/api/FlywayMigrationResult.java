package com.ghostchu.btn.sparkle.plugin.api;

import org.jetbrains.annotations.Nullable;

/**
 * Result of running an isolated plugin Flyway migration.
 */
public record FlywayMigrationResult(
        int migrationsExecuted,
        @Nullable String targetSchemaVersion,
        String historyTable
) {
}
