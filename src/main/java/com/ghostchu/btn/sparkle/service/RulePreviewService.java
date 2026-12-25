package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.controller.ui.dto.RulePreviewModels.RulePreviewEntry;
import com.ghostchu.btn.sparkle.controller.ui.dto.RulePreviewModels.RulePreviewResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.RulePreviewModels.RulePreviewSection;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.mapper.RuleMapper.TagHit;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;

@Service
@Slf4j
public class RulePreviewService {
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
    public RulePreviewService(
            RuleProviderRegistry ruleProviderRegistry,
            IRuleService ruleService
    ) {
        this.denyListProviders = List.of();
        this.allowListProviders = List.of();
        this.permissiveListProviders = List.of();
        this.ruleService = ruleService;
        this.ruleProviderRegistry = ruleProviderRegistry;
    }

    public RulePreviewService(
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

    private List<IPDenyListRuleProvider> effectiveDenyProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.denyListProviders() : denyListProviders;
    }

    private List<IPAllowListRuleProvider> effectiveAllowProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.allowListProviders() : allowListProviders;
    }

    private List<IPPermissiveListRuleProvider> effectivePermissiveProviders() {
        return ruleProviderRegistry != null ? ruleProviderRegistry.permissiveListProviders() : permissiveListProviders;
    }

    public @NotNull RulePreviewResponse preview() {
        List<RulePreviewSection> sections = new ArrayList<>(previewIpSections());

        List<Rule> peerRules = ruleService.list(IRuleService.activeRules()
                .in("type", PEER_RULE_TYPES)
                .orderByAsc("type", "category", "id"));
        Map<String, List<RulePreviewEntry>> peerEntries = new LinkedHashMap<>();
        for (String type : PEER_RULE_TYPES) {
            peerEntries.put(type, new ArrayList<>());
        }
        for (Rule rule : peerRules) {
            peerEntries.computeIfAbsent(rule.getType(), ignored -> new ArrayList<>())
                    .add(new RulePreviewEntry(
                            "manual",
                            rule.getCategory(),
                            rule.getContent()
                    ));
        }
        for (String type : PEER_RULE_TYPES) {
            sections.add(new RulePreviewSection(
                    type,
                    List.copyOf(peerEntries.getOrDefault(type, List.of()))
            ));
        }
        return new RulePreviewResponse(List.copyOf(sections), OffsetDateTime.now(ZoneOffset.UTC));
    }

    private List<RulePreviewSection> previewIpSections() {
        return List.of(
                new RulePreviewSection("ip_denylist", previewIpEntries(effectiveDenyProviders(), "ip_denylist", "ip_tag", true)),
                new RulePreviewSection("ip_allowlist", previewIpEntries(effectiveAllowProviders(), "ip_allowlist", "ip_tag_allowlist", false)),
                new RulePreviewSection("ip_permissivelist", previewIpEntries(effectivePermissiveProviders(), "ip_permissivelist", "ip_tag_permissivelist", true))
        );
    }

    private List<RulePreviewEntry> previewIpEntries(
            List<?> providers,
            String manualType,
            String tagType,
            boolean includeManualRules
    ) {
        List<RulePreviewEntry> entries = new ArrayList<>();
        // Combined manual summary entry (matches the aggregated manual output used by GitHub sync)
        providers.stream()
                .filter(provider -> "manual".equals(providerSource(provider)))
                .findFirst()
                .ifPresent(provider -> {
                    RulePreviewEntry summary = providerEntry(provider, false);
                    entries.add(new RulePreviewEntry("manual-summary", null, summary.content()));
                });

        // Dynamic analysis / GeoIP / BTN bypass providers
        entries.addAll(providerEntries(
                providers.stream().filter(provider -> !"manual".equals(providerSource(provider))).toList(),
                false
        ));

        // Individual manual rules split by category
        if (includeManualRules && ruleService != null) {
            entries.addAll(groupedManualEntries(ruleService.getRulesByType(manualType)));
        }

        // Individual IP tag rules split by tag category
        if (ruleService != null) {
            ruleService.getRulesByType(tagType).stream()
                    .sorted(Comparator.comparing(
                            rule -> rule.getCategory() == null ? "" : rule.getCategory(),
                            String.CASE_INSENSITIVE_ORDER
                    ))
                    .forEach(tag -> entries.add(new RulePreviewEntry(
                            "ip_tag",
                            tag.getCategory(),
                            tag.getContent() == null ? "" : tag.getContent()
                    )));
        }
        return List.copyOf(entries);
    }

    private List<RulePreviewEntry> groupedManualEntries(List<Rule> rules) {
        if (rules == null || rules.isEmpty()) {
            return List.of();
        }
        Map<String, StringJoiner> byCategory = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Rule rule : rules) {
            String category = rule.getCategory() == null ? "" : rule.getCategory();
            StringJoiner joiner = byCategory.computeIfAbsent(category, ignored -> new StringJoiner("\n"));
            if (rule.getContent() != null) {
                rule.getContent().lines()
                        .map(String::strip)
                        .filter(line -> !line.isEmpty())
                        .forEach(joiner::add);
            }
        }
        List<RulePreviewEntry> result = new ArrayList<>(byCategory.size());
        byCategory.forEach((category, joiner) ->
                result.add(new RulePreviewEntry("manual", category, joiner.toString())));
        return result;
    }

    List<RulePreviewSection> ipSections(boolean separateManualRules) {
        List<IPAllowListRuleProvider> allowProviders = effectiveAllowProviders();
        return List.of(
                new RulePreviewSection("ip_denylist", ipDenyEntries(separateManualRules, false)),
                new RulePreviewSection("ip_allowlist", providerEntries(separateManualRules
                        ? allowProviders.stream().filter(provider -> !"manual".equals(providerSource(provider))).toList()
                        : allowProviders)),
                new RulePreviewSection("ip_permissivelist", ipPermissiveEntries(separateManualRules))
        );
    }

    List<RulePreviewEntry> ipPermissiveEntries(boolean separateManualRules) {
        List<IPPermissiveListRuleProvider> permissiveProviders = effectivePermissiveProviders();
        List<RulePreviewEntry> entries = new ArrayList<>(providerEntries(
                separateManualRules
                        ? permissiveProviders.stream()
                                .filter(provider -> !"manual".equals(providerSource(provider)))
                                .toList()
                        : permissiveProviders,
                false
        ));
        if (separateManualRules) {
            ruleService.getRulesByType("ip_permissivelist").forEach(rule ->
                    entries.add(new RulePreviewEntry("manual", rule.getCategory(), rule.getContent())));
        }
        return List.copyOf(entries);
    }

    List<TagHit> matchingTags(String address) {
        return ruleService.matchTagRules(List.of(address));
    }

    List<RulePreviewEntry> ipDenyEntries(boolean separateManualRules, boolean requireComplete) {
        List<RulePreviewEntry> denyEntries = new ArrayList<>(separateManualRules
                ? dynamicDenyEntries(requireComplete) : providerEntries(effectiveDenyProviders(), requireComplete));
        if (separateManualRules) {
            // Single-IP lookups match tags directly in PostgreSQL. Batch conflict detection needs the full list.
            if (requireComplete) {
                ruleService.getRulesByType("ip_tag").forEach(rule ->
                        denyEntries.add(new RulePreviewEntry("manual", rule.getCategory(), rule.getContent())));
            }
            ruleService.getRulesByType("ip_denylist").forEach(rule ->
                    denyEntries.add(new RulePreviewEntry("manual", rule.getCategory(), rule.getContent())));
        }
        return List.copyOf(denyEntries);
    }

    List<RulePreviewEntry> dynamicDenyEntries(boolean requireComplete) {
        return providerEntries(effectiveDenyProviders().stream()
                .filter(provider -> !"manual".equals(providerSource(provider))).toList(), requireComplete);
    }

    List<RulePreviewEntry> providerEntries(List<? extends Object> providers) {
        return providerEntries(providers, false);
    }

    private List<RulePreviewEntry> providerEntries(List<?> providers, boolean requireComplete) {
        return providers.stream()
                .sorted(Comparator.comparing(this::providerSource))
                .map(provider -> providerEntry(provider, requireComplete))
                .toList();
    }

    private RulePreviewEntry providerEntry(Object provider, boolean requireComplete) {
        try {
            String content;
            if (provider instanceof IPDenyListRuleProvider denyProvider) {
                content = denyProvider.getContent();
            } else if (provider instanceof IPAllowListRuleProvider allowProvider) {
                content = allowProvider.getContent();
            } else {
                content = ((IPPermissiveListRuleProvider) provider).getContent();
            }
            return new RulePreviewEntry(
                    providerSource(provider),
                    null,
                    content == null ? "" : content
            );
        } catch (Exception exception) {
            if (requireComplete) {
                throw new IllegalStateException("Unable to load IP deny rules from "
                        + providerSource(provider));
            }
            log.warn("Unable to load rule preview provider {}: {}",
                    providerSource(provider),
                    exception.getMessage());
            return new RulePreviewEntry(providerSource(provider), null, "");
        }
    }

    String providerSource(Object provider) {
        return RuleSubscriptionService.providerSource(provider);
    }
}
