package com.ghostchu.btn.sparkle.plugin.api;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Metadata loaded from {@code META-INF/sparkle-plugin.json} inside a plugin JAR.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PluginDescriptor(
        String id,
        String name,
        String version,
        @Nullable String description,
        @Nullable String author,
        String mainClass,
        @Nullable String minSparkleVersion,
        @Nullable String tablePrefix,
        @Nullable List<String> flywayLocations,
        @Nullable String uiEntry,
        @Nullable List<String> scanPackages,
        @Nullable Map<String, Map<String, Object>> i18n
) {
    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    public PluginDescriptor(
            String id,
            String name,
            String version,
            @Nullable String description,
            @Nullable String author,
            String mainClass,
            @Nullable String minSparkleVersion,
            @Nullable String tablePrefix,
            @Nullable List<String> flywayLocations,
            @Nullable String uiEntry
    ) {
        this(id, name, version, description, author, mainClass, minSparkleVersion,
                tablePrefix, flywayLocations, uiEntry, null, null);
    }

    public PluginDescriptor(
            String id,
            String name,
            String version,
            @Nullable String description,
            @Nullable String author,
            String mainClass,
            @Nullable String minSparkleVersion,
            @Nullable String tablePrefix,
            @Nullable List<String> flywayLocations,
            @Nullable String uiEntry,
            @Nullable List<String> scanPackages
    ) {
        this(id, name, version, description, author, mainClass, minSparkleVersion,
                tablePrefix, flywayLocations, uiEntry, scanPackages, null);
    }

    public void validate() {
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException(
                    "Invalid plugin id '" + id + "': must be 3-64 lowercase alphanumeric characters or hyphens"
            );
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Plugin name is required for plugin '" + id + "'");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("Plugin version is required for plugin '" + id + "'");
        }
        if (mainClass == null || mainClass.isBlank()) {
            throw new IllegalArgumentException("Plugin mainClass is required for plugin '" + id + "'");
        }
    }

    public List<String> resolvedFlywayLocations() {
        return flywayLocations == null ? List.of() : List.copyOf(flywayLocations);
    }

    public List<String> resolvedScanPackages() {
        if (scanPackages == null || scanPackages.isEmpty()) {
            return List.of();
        }
        return scanPackages.stream()
                .filter(p -> p != null && !p.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }

    public String resolvedUiEntry() {
        return (uiEntry == null || uiEntry.isBlank()) ? "index.html" : uiEntry.trim();
    }
}
