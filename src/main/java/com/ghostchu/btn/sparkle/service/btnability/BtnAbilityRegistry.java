package com.ghostchu.btn.sparkle.service.btnability;

import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Dynamic registry aggregating built-in Spring {@link SparkleBtnAbility} beans with
 * runtime-registered plugin BTN capabilities.
 */
@Service
public class BtnAbilityRegistry {
    public record RegisteredAbility(String pluginId, SparkleBtnAbility ability) {
    }

    private final List<SparkleBtnAbility> builtInAbilities;
    private final Set<String> builtInKeys;
    private final CopyOnWriteArrayList<RegisteredAbility> dynamicAbilities =
            new CopyOnWriteArrayList<>();

    @Autowired
    public BtnAbilityRegistry(
            @Autowired(required = false) @Nullable List<SparkleBtnAbility> builtInAbilities
    ) {
        this.builtInAbilities = builtInAbilities == null ? List.of() : List.copyOf(builtInAbilities);
        this.builtInKeys = this.builtInAbilities.stream()
                .map(SparkleBtnAbility::getConfigKey)
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
    }

    public List<SparkleBtnAbility> builtInAbilities() {
        return builtInAbilities;
    }

    public List<RegisteredAbility> dynamicAbilities() {
        return List.copyOf(dynamicAbilities);
    }

    /**
     * Returns all built-in abilities followed by dynamic plugin abilities whose
     * {@code configKey} does not collide with a built-in ability.
     */
    public List<SparkleBtnAbility> allAbilities() {
        if (dynamicAbilities.isEmpty()) {
            return builtInAbilities;
        }
        Map<String, SparkleBtnAbility> combined = new LinkedHashMap<>();
        for (SparkleBtnAbility ability : builtInAbilities) {
            if (ability != null && ability.getConfigKey() != null) {
                combined.put(ability.getConfigKey(), ability);
            }
        }
        for (RegisteredAbility entry : dynamicAbilities) {
            SparkleBtnAbility ability = entry.ability();
            String key = ability == null ? null : ability.getConfigKey();
            if (key != null && !key.isBlank() && !builtInKeys.contains(key)) {
                combined.put(key, ability);
            }
        }
        return new ArrayList<>(combined.values());
    }

    public void register(String pluginId, SparkleBtnAbility ability) {
        Objects.requireNonNull(pluginId, "pluginId");
        Objects.requireNonNull(ability, "ability");
        String configKey = ability.getConfigKey();
        if (configKey == null || configKey.isBlank()) {
            throw new IllegalArgumentException("BTN ability configKey must not be blank");
        }
        if (builtInKeys.contains(configKey)) {
            throw new IllegalArgumentException(
                    "Plugin '" + pluginId + "' cannot override built-in BTN ability '" + configKey + "'"
            );
        }
        dynamicAbilities.removeIf(entry ->
                pluginId.equals(entry.pluginId()) && configKey.equals(entry.ability().getConfigKey()));
        dynamicAbilities.add(new RegisteredAbility(pluginId, ability));
    }

    public void unregisterPlugin(String pluginId) {
        if (pluginId == null) {
            return;
        }
        dynamicAbilities.removeIf(entry -> pluginId.equals(entry.pluginId()));
    }
}
