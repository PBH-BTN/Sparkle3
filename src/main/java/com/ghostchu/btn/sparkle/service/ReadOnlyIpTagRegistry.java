package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.plugin.api.ReadOnlyIpTagProvider;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Registry for read-only IP tag providers supplied by Sparkle3 plugins or built-in beans.
 */
@Service
@Slf4j
public class ReadOnlyIpTagRegistry {
    public record RegisteredProvider(String pluginId, ReadOnlyIpTagProvider provider) {
    }

    public record ProviderMetadata(
            String providerId,
            String pluginId,
            @Nullable String categoryName,
            String name,
            String color,
            @Nullable String icon,
            boolean enabled,
            long entryCount,
            @Nullable OffsetDateTime updatedAt
    ) {
    }

    private final List<ReadOnlyIpTagProvider> builtInProviders;
    private final CopyOnWriteArrayList<RegisteredProvider> dynamicProviders = new CopyOnWriteArrayList<>();

    @Autowired
    public ReadOnlyIpTagRegistry(@Autowired(required = false) @Nullable List<ReadOnlyIpTagProvider> builtInProviders) {
        this.builtInProviders = builtInProviders == null ? List.of() : List.copyOf(builtInProviders);
    }

    public void register(String pluginId, ReadOnlyIpTagProvider provider) {
        Objects.requireNonNull(pluginId, "pluginId");
        Objects.requireNonNull(provider, "provider");
        if (dynamicProviders.stream().noneMatch(e -> pluginId.equals(e.pluginId()) && e.provider() == provider)) {
            dynamicProviders.add(new RegisteredProvider(pluginId, provider));
        }
    }

    public void unregisterPlugin(String pluginId) {
        if (pluginId == null) {
            return;
        }
        dynamicProviders.removeIf(entry -> pluginId.equals(entry.pluginId()));
    }

    public Map<String, List<ReadOnlyIpTagProvider.ResolvedTag>> lookup(Collection<String> addresses) {
        if (addresses == null || addresses.isEmpty()) {
            return Map.of();
        }
        if (builtInProviders.isEmpty() && dynamicProviders.isEmpty()) {
            return Map.of();
        }
        Map<String, List<ReadOnlyIpTagProvider.ResolvedTag>> merged = new LinkedHashMap<>();
        for (ReadOnlyIpTagProvider provider : builtInProviders) {
            collectFromProvider("built-in", provider, addresses, merged);
        }
        for (RegisteredProvider entry : dynamicProviders) {
            collectFromProvider(entry.pluginId(), entry.provider(), addresses, merged);
        }
        return merged;
    }

    public List<ProviderMetadata> listProviders() {
        List<ProviderMetadata> result = new ArrayList<>();
        for (ReadOnlyIpTagProvider provider : builtInProviders) {
            addMetadata("built-in", provider, result);
        }
        for (RegisteredProvider entry : dynamicProviders) {
            addMetadata(entry.pluginId(), entry.provider(), result);
        }
        return List.copyOf(result);
    }

    private void collectFromProvider(
            String owner,
            ReadOnlyIpTagProvider provider,
            Collection<String> addresses,
            Map<String, List<ReadOnlyIpTagProvider.ResolvedTag>> merged
    ) {
        try {
            if (!provider.isEnabled()) {
                return;
            }
            Map<String, List<ReadOnlyIpTagProvider.ResolvedTag>> matches = provider.lookup(addresses);
            if (matches == null || matches.isEmpty()) {
                return;
            }
            matches.forEach((address, tags) -> {
                if (address == null || tags == null || tags.isEmpty()) {
                    return;
                }
                List<ReadOnlyIpTagProvider.ResolvedTag> bucket =
                        merged.computeIfAbsent(address, ignored -> new ArrayList<>());
                for (var tag : tags) {
                    if (tag != null && tag.name() != null && !tag.name().isBlank()) {
                        bucket.add(tag);
                    }
                }
            });
        } catch (Exception e) {
            log.warn("Read-only IP tag provider from '{}' failed during lookup: {}", owner, e.getMessage());
        }
    }

    private void addMetadata(String owner, ReadOnlyIpTagProvider provider, List<ProviderMetadata> target) {
        try {
            var def = provider.getDefinition();
            if (def == null) {
                return;
            }
            target.add(new ProviderMetadata(
                    def.providerId(),
                    owner,
                    def.categoryName(),
                    def.name(),
                    def.color(),
                    def.icon(),
                    provider.isEnabled(),
                    Math.max(0L, def.entryCount()),
                    def.updatedAt()
            ));
        } catch (Exception e) {
            log.warn("Failed to read metadata from read-only IP tag provider '{}': {}", owner, e.getMessage());
        }
    }
}
