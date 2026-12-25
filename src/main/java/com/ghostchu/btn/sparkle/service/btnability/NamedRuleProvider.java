package com.ghostchu.btn.sparkle.service.btnability;

import org.jetbrains.annotations.Nullable;

/**
 * Optional metadata interface for IP rule providers (built-in or plugin-provided)
 * to expose a stable source identifier and human-readable display name without
 * requiring hardcoded switch mappings.
 */
public interface NamedRuleProvider {
    /**
     * Stable identifier used in rule subscriptions, preview entries, and IP query labels.
     * Example: "qbt-badpeers-detector" or "overdownload".
     */
    String getSourceId();

    /**
     * Human-readable display name shown when no localized override is present.
     */
    default String getDisplayName() {
        return getSourceId();
    }

    /**
     * Optional description of this rule provider.
     */
    default @Nullable String getDescription() {
        return null;
    }
}
