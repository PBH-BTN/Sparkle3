package com.ghostchu.btn.sparkle.plugin.api;

import org.jetbrains.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Extension point for plugins to supply read-only, non-editable IP tags.
 * Tags returned by this provider are merged into IP lookups across Sparkle3
 * without being modifiable or deletable in standard IP tag management.
 */
public interface ReadOnlyIpTagProvider {

    boolean isEnabled();

    TagDefinition getDefinition();

    /**
     * Resolves read-only tags for a batch of canonical IP address strings.
     *
     * @param addresses distinct IP address strings
     * @return map of IP address string -> list of matched read-only tags
     */
    Map<String, List<ResolvedTag>> lookup(Collection<String> addresses);

    record TagDefinition(
            String providerId,
            @Nullable String categoryName,
            String name,
            String color,
            @Nullable String icon,
            long entryCount,
            @Nullable OffsetDateTime updatedAt
    ) {
    }

    record ResolvedTag(
            @Nullable String categoryName,
            String name,
            String color,
            @Nullable String icon
    ) {
    }
}
