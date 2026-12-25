package com.ghostchu.btn.sparkle.plugin.api;

import org.jetbrains.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * Represents a single navigation item under a plugin's left sub-menu in the Admin Plugins tab.
 */
public record PluginMenuItem(
        String id,
        String labelZh,
        String labelEn,
        @Nullable String icon,
        int order
) {
    private static final Pattern ID_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,63}$");

    public PluginMenuItem {
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid menu item id: " + id);
        }
        if (labelZh == null || labelZh.isBlank()) {
            throw new IllegalArgumentException("labelZh is required for menu item " + id);
        }
        if (labelEn == null || labelEn.isBlank()) {
            throw new IllegalArgumentException("labelEn is required for menu item " + id);
        }
    }
}
