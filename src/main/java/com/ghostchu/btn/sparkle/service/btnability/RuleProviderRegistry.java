package com.ghostchu.btn.sparkle.service.btnability;

import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Dynamic registry aggregating built-in Spring IP rule providers with runtime-registered
 * plugin providers across denylist, allowlist, and permissive list channels.
 */
@Service
public class RuleProviderRegistry {
    public record RegisteredProvider<T>(String pluginId, T provider) {
    }

    private final List<IPDenyListRuleProvider> builtInDenyProviders;
    private final List<IPAllowListRuleProvider> builtInAllowProviders;
    private final List<IPPermissiveListRuleProvider> builtInPermissiveProviders;

    private final CopyOnWriteArrayList<RegisteredProvider<IPDenyListRuleProvider>> dynamicDenyProviders =
            new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<RegisteredProvider<IPAllowListRuleProvider>> dynamicAllowProviders =
            new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<RegisteredProvider<IPPermissiveListRuleProvider>> dynamicPermissiveProviders =
            new CopyOnWriteArrayList<>();

    @Autowired
    public RuleProviderRegistry(
            @Autowired(required = false) @Nullable List<IPDenyListRuleProvider> builtInDenyProviders,
            @Autowired(required = false) @Nullable List<IPAllowListRuleProvider> builtInAllowProviders,
            @Autowired(required = false) @Nullable List<IPPermissiveListRuleProvider> builtInPermissiveProviders
    ) {
        this.builtInDenyProviders = builtInDenyProviders == null ? List.of() : List.copyOf(builtInDenyProviders);
        this.builtInAllowProviders = builtInAllowProviders == null ? List.of() : List.copyOf(builtInAllowProviders);
        this.builtInPermissiveProviders = builtInPermissiveProviders == null ? List.of() : List.copyOf(builtInPermissiveProviders);
    }

    public List<IPDenyListRuleProvider> denyListProviders() {
        if (dynamicDenyProviders.isEmpty()) {
            return builtInDenyProviders;
        }
        List<IPDenyListRuleProvider> combined = new ArrayList<>(builtInDenyProviders.size() + dynamicDenyProviders.size());
        combined.addAll(builtInDenyProviders);
        for (var entry : dynamicDenyProviders) {
            combined.add(entry.provider());
        }
        return List.copyOf(combined);
    }

    public List<IPAllowListRuleProvider> allowListProviders() {
        if (dynamicAllowProviders.isEmpty()) {
            return builtInAllowProviders;
        }
        List<IPAllowListRuleProvider> combined = new ArrayList<>(builtInAllowProviders.size() + dynamicAllowProviders.size());
        combined.addAll(builtInAllowProviders);
        for (var entry : dynamicAllowProviders) {
            combined.add(entry.provider());
        }
        return List.copyOf(combined);
    }

    public List<IPPermissiveListRuleProvider> permissiveListProviders() {
        if (dynamicPermissiveProviders.isEmpty()) {
            return builtInPermissiveProviders;
        }
        List<IPPermissiveListRuleProvider> combined = new ArrayList<>(builtInPermissiveProviders.size() + dynamicPermissiveProviders.size());
        combined.addAll(builtInPermissiveProviders);
        for (var entry : dynamicPermissiveProviders) {
            combined.add(entry.provider());
        }
        return List.copyOf(combined);
    }

    public List<RegisteredProvider<IPDenyListRuleProvider>> dynamicDenyListProviders() {
        return List.copyOf(dynamicDenyProviders);
    }

    public List<RegisteredProvider<IPAllowListRuleProvider>> dynamicAllowListProviders() {
        return List.copyOf(dynamicAllowProviders);
    }

    public List<RegisteredProvider<IPPermissiveListRuleProvider>> dynamicPermissiveListProviders() {
        return List.copyOf(dynamicPermissiveProviders);
    }

    public void registerDenyList(String pluginId, IPDenyListRuleProvider provider) {
        Objects.requireNonNull(pluginId, "pluginId");
        Objects.requireNonNull(provider, "provider");
        if (dynamicDenyProviders.stream().noneMatch(e -> pluginId.equals(e.pluginId()) && e.provider() == provider)) {
            dynamicDenyProviders.add(new RegisteredProvider<>(pluginId, provider));
        }
    }

    public void registerAllowList(String pluginId, IPAllowListRuleProvider provider) {
        Objects.requireNonNull(pluginId, "pluginId");
        Objects.requireNonNull(provider, "provider");
        if (dynamicAllowProviders.stream().noneMatch(e -> pluginId.equals(e.pluginId()) && e.provider() == provider)) {
            dynamicAllowProviders.add(new RegisteredProvider<>(pluginId, provider));
        }
    }

    public void registerPermissiveList(String pluginId, IPPermissiveListRuleProvider provider) {
        Objects.requireNonNull(pluginId, "pluginId");
        Objects.requireNonNull(provider, "provider");
        if (dynamicPermissiveProviders.stream().noneMatch(e -> pluginId.equals(e.pluginId()) && e.provider() == provider)) {
            dynamicPermissiveProviders.add(new RegisteredProvider<>(pluginId, provider));
        }
    }

    public void unregisterPlugin(String pluginId) {
        if (pluginId == null) {
            return;
        }
        dynamicDenyProviders.removeIf(entry -> pluginId.equals(entry.pluginId()));
        dynamicAllowProviders.removeIf(entry -> pluginId.equals(entry.pluginId()));
        dynamicPermissiveProviders.removeIf(entry -> pluginId.equals(entry.pluginId()));
    }

    public @Nullable String findDisplayName(@Nullable String sourceId) {
        if (sourceId == null || sourceId.isBlank()) {
            return null;
        }
        for (Object provider : allProviders()) {
            if (provider instanceof NamedRuleProvider named
                    && sourceId.equals(RuleSubscriptionService.providerSource(provider))) {
                String displayName = named.getDisplayName();
                if (displayName != null && !displayName.isBlank()) {
                    return displayName;
                }
            }
        }
        return null;
    }

    private List<Object> allProviders() {
        List<Object> all = new ArrayList<>();
        all.addAll(builtInDenyProviders);
        all.addAll(builtInAllowProviders);
        all.addAll(builtInPermissiveProviders);
        for (var entry : dynamicDenyProviders) all.add(entry.provider());
        for (var entry : dynamicAllowProviders) all.add(entry.provider());
        for (var entry : dynamicPermissiveProviders) all.add(entry.provider());
        return all;
    }
}
