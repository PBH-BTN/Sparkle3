package com.ghostchu.btn.sparkle.autoconfig;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlywayMigrationVersioningTest {
    private static final Pattern VERSIONED_SQL = Pattern.compile("^V(\\d+)__.+\\.sql$");

    @Test
    void versionedMigrationsHaveUniqueVersionNumbersAndMatchingConfigs() throws Exception {
        var resolver = new PathMatchingResourcePatternResolver();
        Resource[] sqlResources = resolver.getResources("classpath:db/migration/*.sql");
        assertFalse(sqlResources.length == 0, "Expected Flyway SQL migrations on classpath");

        Map<Integer, String> seenVersions = new HashMap<>();
        Set<String> sqlFiles = new HashSet<>();
        for (Resource resource : sqlResources) {
            String filename = resource.getFilename();
            assertTrue(filename != null, "Migration filename must not be null");
            sqlFiles.add(filename);
            Matcher matcher = VERSIONED_SQL.matcher(filename);
            if (matcher.matches()) {
                int version = Integer.parseInt(matcher.group(1));
                String previous = seenVersions.put(version, filename);
                assertNull(previous, () -> "Duplicate Flyway migration version V" + version + ": "
                        + previous + " and " + filename);
            }
        }

        Resource[] confResources = resolver.getResources("classpath:db/migration/*.sql.conf");
        for (Resource resource : confResources) {
            String filename = resource.getFilename();
            assertTrue(filename != null && filename.endsWith(".conf"));
            String pairedSql = filename.substring(0, filename.length() - ".conf".length());
            assertTrue(sqlFiles.contains(pairedSql), () -> "Orphan Flyway config file without SQL: " + filename);
        }
    }
}
