package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.NamedRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import com.ghostchu.btn.sparkle.service.impl.RuleServiceImpl;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

@Service
public class RuleSubscriptionService {
    public static final String MODE_BLACKLIST = "BLACKLIST";
    public static final String MODE_WHITELIST = "WHITELIST";

    private static final List<String> PEER_RULE_TYPES = List.of(
            "peer_id",
            "client_name",
            "port",
            "script"
    );

    private final List<IPDenyListRuleProvider> denyListProviders;
    private final List<IPAllowListRuleProvider> allowListProviders;
    private final List<IPPermissiveListRuleProvider> permissiveListProviders;
    private final IRuleService ruleService;
    private final @Nullable RuleProviderRegistry ruleProviderRegistry;

    @Autowired
    public RuleSubscriptionService(
            RuleProviderRegistry ruleProviderRegistry,
            IRuleService ruleService
    ) {
        this.denyListProviders = List.of();
        this.allowListProviders = List.of();
        this.permissiveListProviders = List.of();
        this.ruleService = ruleService;
        this.ruleProviderRegistry = ruleProviderRegistry;
    }

    public RuleSubscriptionService(
            List<IPDenyListRuleProvider> denyListProviders,
            List<IPAllowListRuleProvider> allowListProviders,
            List<IPPermissiveListRuleProvider> permissiveListProviders,
            IRuleService ruleService
    ) {
        this.denyListProviders = denyListProviders;
        this.allowListProviders = allowListProviders;
        this.permissiveListProviders = permissiveListProviders;
        this.ruleService = ruleService;
        this.ruleProviderRegistry = null;
    }

    public static String providerSource(Object provider) {
        if (provider instanceof NamedRuleProvider named) {
            String sourceId = named.getSourceId();
            if (sourceId != null && !sourceId.isBlank()) {
                return sourceId.trim();
            }
        }
        Class<?> targetClass = AopUtils.getTargetClass(provider);
        if (RuleServiceImpl.class.isAssignableFrom(targetClass)) {
            return "manual";
        }
        String simpleName = targetClass.getSimpleName();
        return switch (simpleName) {
            case "RuleServiceImpl", "ManualIpAllowListRuleProvider", "ManualIpPermissiveListRuleProvider" -> "manual";
            case "AnalyseRuleOverDownloadServiceImpl" -> "overdownload";
            case "AnalyseRuleUnTrustVoteServiceImpl" -> "untrusted-vote";
            case "AnalyseRuleConcurrentDownloadServiceImpl" -> "concurrent-download";
            case "AnalyseMassDownloadServiceImpl" -> "mass-download-monitor";
            case "AnalyseRandomIdentityServiceImpl" -> "random-identity";
            case "AnalyseRain000IdentityServiceImpl" -> "rain000-identity";
            case "AnalyseGopeedDevIdentityServiceImpl" -> "gopeeddev-identity";
            case "AnalyseDatacenterHighRiskServiceImpl" -> "datacenter-high-risk";
            case "GeoIpCityBlacklistService" -> "geoip-city-blacklist";
            case "GeoIpPermissiveService" -> "geoip-permissive";
            case "AnalyseBtnBypassServiceImpl" -> "btn-bypass";
            default -> simpleName;
        };
    }

    public static String providerKey(String type, String source) {
        return type + ":" + source;
    }

    public static String manualKey(String type, String category) {
        return type + ":manual:" + category;
    }

    public static String ipTagKey(String type, String category) {
        return type + ":ip_tag:" + category;
    }

    public static String normalizeMode(@Nullable String mode) {
        if (mode == null || mode.isBlank()) {
            return MODE_BLACKLIST;
        }
        String upper = mode.trim().toUpperCase(Locale.ROOT);
        if (MODE_WHITELIST.equals(upper)) {
            return MODE_WHITELIST;
        }
        if (MODE_BLACKLIST.equals(upper)) {
            return MODE_BLACKLIST;
        }
        throw new IllegalArgumentException("Unsupported rule filter mode: " + mode);
    }

    public static List<String> normalizeSelectedKeys(@Nullable List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        Set<String> sorted = new TreeSet<>();
        for (String key : keys) {
            if (key == null) {
                continue;
            }
            String trimmed = key.trim();
            if (!trimmed.isEmpty()) {
                sorted.add(trimmed);
            }
        }
        return List.copyOf(sorted);
    }

    public static @NotNull FilterPolicy resolvePolicy(@Nullable Userapp userapp) {
        if (userapp == null || !Boolean.FALSE.equals(userapp.getUseManagedRules())) {
            return FilterPolicy.ALL_ENABLED;
        }
        String mode;
        try {
            mode = normalizeMode(userapp.getRuleFilterMode());
        } catch (IllegalArgumentException ignored) {
            mode = MODE_BLACKLIST;
        }
        List<String> normalizedKeys = normalizeSelectedKeys(userapp.getRuleFilterSets());
        if (MODE_BLACKLIST.equals(mode) && normalizedKeys.isEmpty()) {
            return FilterPolicy.ALL_ENABLED;
        }
        String profileHash = computeProfileHash(mode, normalizedKeys);
        return new FilterPolicy(false, mode, Set.copyOf(normalizedKeys), profileHash);
    }

    public @NotNull List<SelectableRuleset> listSelectableRulesets() {
        List<SelectableRuleset> result = new ArrayList<>();
        appendDynamicProviders(result, "ip_denylist", effectiveDenyProviders());
        appendManualCategories(result, "ip_denylist", ruleService.getRulesByType("ip_denylist"));
        appendTagCategories(result, "ip_denylist", ruleService.getRulesByType("ip_tag"));

        appendDynamicProviders(result, "ip_allowlist", effectiveAllowProviders());
        appendTagCategories(result, "ip_allowlist", ruleService.getRulesByType("ip_tag_allowlist"));

        appendDynamicProviders(result, "ip_permissivelist", effectivePermissiveProviders());
        appendManualCategories(result, "ip_permissivelist", ruleService.getRulesByType("ip_permissivelist"));
        appendTagCategories(result, "ip_permissivelist", ruleService.getRulesByType("ip_tag_permissivelist"));

        List<Rule> peerRules = ruleService.list(IRuleService.activeRules()
                .in("type", PEER_RULE_TYPES)
                .orderByAsc("type", "category", "id"));
        for (String type : PEER_RULE_TYPES) {
            List<Rule> rulesForType = peerRules.stream()
                    .filter(rule -> type.equals(rule.getType()))
                    .toList();
            appendManualCategories(result, type, rulesForType);
        }
        return List.copyOf(result);
    }

    private List<IPDenyListRuleProvider> effectiveDenyProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.denyListProviders() : denyListProviders;
    }

    private List<IPAllowListRuleProvider> effectiveAllowProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.allowListProviders() : allowListProviders;
    }

    private List<IPPermissiveListRuleProvider> effectivePermissiveProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.permissiveListProviders() : permissiveListProviders;
    }

    private void appendDynamicProviders(List<SelectableRuleset> target, String type, List<?> providers) {
        Set<String> seen = new LinkedHashSet<>();
        providers.stream()
                .map(RuleSubscriptionService::providerSource)
                .filter(source -> !"manual".equals(source))
                .sorted(Comparator.naturalOrder())
                .forEach(source -> {
                    if (seen.add(source)) {
                        target.add(new SelectableRuleset(
                                providerKey(type, source),
                                type,
                                source,
                                null
                        ));
                    }
                });
    }

    private void appendManualCategories(List<SelectableRuleset> target, String type, List<Rule> rules) {
        if (rules == null || rules.isEmpty()) {
            return;
        }
        Set<String> categories = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Rule rule : rules) {
            if (rule.getCategory() != null && !rule.getCategory().isBlank()) {
                categories.add(rule.getCategory());
            }
        }
        for (String category : categories) {
            target.add(new SelectableRuleset(
                    manualKey(type, category),
                    type,
                    "manual",
                    category
            ));
        }
    }

    private void appendTagCategories(List<SelectableRuleset> target, String type, List<Rule> tagRules) {
        if (tagRules == null || tagRules.isEmpty()) {
            return;
        }
        Set<String> categories = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Rule rule : tagRules) {
            if (rule.getCategory() != null && !rule.getCategory().isBlank()) {
                categories.add(rule.getCategory());
            }
        }
        for (String category : categories) {
            target.add(new SelectableRuleset(
                    ipTagKey(type, category),
                    type,
                    "ip_tag",
                    category
            ));
        }
    }

    private static String computeProfileHash(String mode, List<String> sortedKeys) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(mode.getBytes(StandardCharsets.UTF_8));
            for (String key : sortedKeys) {
                digest.update((byte) '\n');
                digest.update(key.getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest()).substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public record FilterPolicy(
            boolean allEnabled,
            String mode,
            Set<String> selectedKeys,
            @Nullable String cacheProfileHash
    ) {
        public static final FilterPolicy ALL_ENABLED =
                new FilterPolicy(true, MODE_BLACKLIST, Set.of(), null);

        public boolean allows(String ruleSetKey) {
            if (allEnabled) {
                return true;
            }
            if (MODE_WHITELIST.equals(mode)) {
                return selectedKeys.contains(ruleSetKey);
            }
            return !selectedKeys.contains(ruleSetKey);
        }
    }

    public record SelectableRuleset(
            @Schema(description = "Unique identifier of the ruleset.")
            String key,
            @Schema(description = "Rule type such as ip_denylist, ip_allowlist, ip_permissivelist, peer_id, client_name, port, or script.")
            String type,
            @Schema(description = "Rule source identifier such as overdownload, manual, or ip_tag.")
            String source,
            @Schema(description = "Category name for manual or IP tag rulesets, or null for dynamic providers.", nullable = true)
            @Nullable String category
    ) {
    }
}
