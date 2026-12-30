package com.ghostchu.btn.sparkle.service.abuseipdb;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.mapper.AbuseIpDbReportRecordMapper;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.mapper.RuleMapper;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.NamedRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import com.ghostchu.btn.sparkle.service.ipquery.IpScope;
import com.ghostchu.btn.sparkle.util.ipdb.IPDBManager;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import inet.ipaddr.IPAddress;
import inet.ipaddr.IPAddressString;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Extracts candidate single IP entries from existing BTN rule providers, rule categories,
 * and IP tags, and evaluates allowlist membership without expanding CIDR blocks.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AbuseIpDbSourceExtractor {
    private static final int MAX_TAG_EXTRACT = 20_000;
    private static final int MAX_PROVIDER_EXTRACT = 20_000;
    private static final String MODULE_PREFIX = "com.ghostchu.peerbanhelper.module.impl.rule.";

    private final RuleProviderRegistry ruleProviderRegistry;
    private final RuleMapper ruleMapper;
    private final IpTagMapper ipTagMapper;
    private final AbuseIpDbReportRecordMapper recordMapper;
    private final IPDBManager ipdbManager;

    public record RuleProviderOption(
            @Schema(description = "Stable rule provider source identifier.") String id,
            @Schema(description = "Human-readable rule provider name.") String name
    ) {
    }

    public record CandidateEntry(
            String rawInput,
            String sourceType,
            String sourceName,
            String ruleName,
            String ruleCategory,
            String tagName,
            String tagCategory
    ) {
    }

    public List<RuleProviderOption> listRuleProviders() {
        List<RuleProviderOption> options = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (IPDenyListRuleProvider provider : ruleProviderRegistry.denyListProviders()) {
            String id = providerId(provider);
            if (seen.add(id)) {
                options.add(new RuleProviderOption(id, providerDisplayName(provider)));
            }
        }
        return options;
    }

    public List<String> listRuleCategories() {
        return recordMapper.selectRuleCategories();
    }

    public List<CandidateEntry> extractFromSource(
            String sourceType,
            String sourceKey,
            boolean includeUserTags,
            boolean includeSubscriptions,
            int maxItems
    ) {
        int limit = Math.max(1, Math.min(maxItems, MAX_TAG_EXTRACT));
        return switch (sourceType) {
            case "RULE_PROVIDER" -> extractFromRuleProvider(sourceKey, limit);
            case "RULE_CATEGORY" -> extractFromRuleCategory(sourceKey, includeUserTags, includeSubscriptions, limit);
            case "IP_TAG" -> extractFromIpTag(parseLong(sourceKey), includeUserTags, includeSubscriptions, limit);
            case "IP_TAG_CATEGORY" -> extractFromIpTagCategory(parseLong(sourceKey), includeUserTags, includeSubscriptions, limit);
            default -> List.of();
        };
    }

    public List<IPAddress> loadAllowlistBlocks() {
        List<IPAddress> blocks = new ArrayList<>();
        for (IPAllowListRuleProvider provider : ruleProviderRegistry.allowListProviders()) {
            String content = safeContent(provider);
            if (content.isBlank()) {
                continue;
            }
            for (String line : content.split("\\R")) {
                String trimmed = stripComment(line);
                if (trimmed.isEmpty()) {
                    continue;
                }
                IPAddressString parsed = new IPAddressString(trimmed);
                if (parsed.isValid()) {
                    IPAddress address = parsed.getAddress();
                    if (address != null) {
                        blocks.add(address.toPrefixBlock());
                    }
                }
            }
        }
        return blocks;
    }

    public boolean isAllowlisted(IpScope scope, List<IPAddress> allowlistBlocks) {
        IPAddress target = scope.address().withoutPrefixLength();
        for (IPAddress block : allowlistBlocks) {
            if (block.contains(target)) {
                return true;
            }
        }
        return false;
    }

    public AbuseIpDbTemplateRenderer.TemplateContext buildContext(
            CandidateEntry entry,
            IpScope scope,
            int banWindowHours
    ) {
        int window = Math.max(1, Math.min(banWindowHours, 720));
        OffsetDateTime since = OffsetDateTime.now(ZoneOffset.UTC).minusHours(window);
        long banCount = 0;
        long distinctApps = 0;
        OffsetDateTime firstSeen = null;
        OffsetDateTime lastSeen = null;
        List<String> topModules = List.of();
        List<String> topClients = List.of();
        try {
            AbuseIpDbReportRecordMapper.BanStatsRow stats = recordMapper.queryBanStatsForIp(scope.normalizedAddress(), since);
            if (stats != null) {
                banCount = stats.banCount();
                distinctApps = stats.distinctApps();
                firstSeen = stats.firstSeen();
                lastSeen = stats.lastSeen();
            }
            if (banCount > 0) {
                topModules = recordMapper.queryTopModulesForIp(scope.normalizedAddress(), since).stream()
                        .map(AbuseIpDbSourceExtractor::shortModuleName)
                        .toList();
                topClients = recordMapper.queryTopClientsForIp(scope.normalizedAddress(), since);
            }
        } catch (Exception exception) {
            log.debug("Unable to fetch ban context for {}: {}", scope.normalizedAddress(), exception.getMessage());
        }

        String asn = "";
        String country = "";
        try {
            IPGeoData geo = ipdbManager.queryIPDB(scope.address().withoutPrefixLength().toInetAddress()).geoData().get();
            if (geo != null) {
                if (geo.getAs() != null && geo.getAs().getNumber() != null) {
                    asn = "AS" + geo.getAs().getNumber();
                }
                if (geo.getCountry() != null && geo.getCountry().getIso() != null) {
                    country = geo.getCountry().getIso();
                }
            }
        } catch (Exception ignored) {
            // Geo enrichment is best-effort
        }

        return new AbuseIpDbTemplateRenderer.TemplateContext(
                scope.normalizedAddress(),
                entry.sourceType(),
                entry.ruleName(),
                entry.ruleCategory(),
                entry.tagName(),
                entry.tagCategory(),
                banCount,
                window + "h",
                distinctApps,
                topModules,
                topClients,
                asn,
                country,
                firstSeen,
                lastSeen,
                OffsetDateTime.now(ZoneOffset.UTC)
        );
    }

    private List<CandidateEntry> extractFromRuleProvider(String sourceId, int limit) {
        List<CandidateEntry> entries = new ArrayList<>();
        for (IPDenyListRuleProvider provider : ruleProviderRegistry.denyListProviders()) {
            if (!providerId(provider).equals(sourceId)) {
                continue;
            }
            String displayName = providerDisplayName(provider);
            for (String line : safeContent(provider).split("\\R")) {
                String trimmed = stripComment(line);
                if (trimmed.isEmpty()) {
                    continue;
                }
                entries.add(new CandidateEntry(
                        trimmed, "RULE_PROVIDER", displayName, displayName, "", "", ""
                ));
                if (entries.size() >= Math.min(limit, MAX_PROVIDER_EXTRACT)) {
                    return entries;
                }
            }
        }
        return entries;
    }

    public List<String> extractHitIpsInCidr(String canonicalCidr, int banWindowHours, int limit) {
        int window = Math.max(1, Math.min(banWindowHours, 720));
        int safeLimit = Math.max(1, Math.min(limit, 500));
        OffsetDateTime since = OffsetDateTime.now(ZoneOffset.UTC).minusHours(window);
        return recordMapper.selectHitIpsInCidr(canonicalCidr, since, safeLimit);
    }

    private List<CandidateEntry> extractFromRuleCategory(
            String category,
            boolean includeUserTags,
            boolean includeSubscriptions,
            int limit
    ) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<Rule> rules = ruleMapper.selectList(
                new QueryWrapper<Rule>()
                        .eq("category", category)
                        .in("type", List.of("ip_denylist", "ip_tag"))
                        .last("LIMIT " + limit)
        );
        List<CandidateEntry> entries = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Rule rule : rules) {
            if (entries.size() >= limit) {
                break;
            }
            if (!rule.activeAt(now) || rule.getContent() == null || rule.getContent().isBlank()) {
                continue;
            }
            if ("ip_tag".equals(rule.getType())) {
                Long tagId = parseLong(rule.getContent());
                if (tagId == null || tagId <= 0) {
                    continue;
                }
                IpTagModels.TagInfo info = ipTagMapper.find(tagId);
                String tagName = info != null && info.name() != null ? info.name() : "tag:" + tagId;
                String tagCategory = info != null && info.categoryName() != null ? info.categoryName() : "";
                int remaining = limit - entries.size();
                for (String subnet : recordMapper.selectTagManualSubnets(tagId, includeUserTags, remaining)) {
                    if (seen.add(subnet)) {
                        entries.add(new CandidateEntry(
                                subnet, "RULE_CATEGORY", category, category, category, tagName, tagCategory
                        ));
                    }
                    if (entries.size() >= limit) {
                        break;
                    }
                }
                if (includeSubscriptions && entries.size() < limit) {
                    int subRemaining = limit - entries.size();
                    for (String subnet : recordMapper.selectTagSubscriptionSubnets(tagId, subRemaining)) {
                        if (seen.add(subnet)) {
                            entries.add(new CandidateEntry(
                                    subnet, "RULE_CATEGORY", category, category, category, tagName, tagCategory
                            ));
                        }
                        if (entries.size() >= limit) {
                            break;
                        }
                    }
                }
            } else {
                for (String line : rule.getContent().split("\\R")) {
                    String trimmed = stripComment(line);
                    if (trimmed.isEmpty()) {
                        continue;
                    }
                    if (seen.add(trimmed)) {
                        entries.add(new CandidateEntry(
                                trimmed,
                                "RULE_CATEGORY",
                                category,
                                category,
                                category,
                                "",
                                ""
                        ));
                    }
                    if (entries.size() >= limit) {
                        break;
                    }
                }
            }
        }
        return entries;
    }

    private List<CandidateEntry> extractFromIpTag(@Nullable Long tagId, boolean includeUserTags,
                                                  boolean includeSubscriptions, int limit) {
        if (tagId == null || tagId <= 0) {
            return List.of();
        }
        IpTagModels.TagInfo info = ipTagMapper.find(tagId);
        if (info == null) {
            return List.of();
        }
        String tagName = info.name() == null ? "tag:" + tagId : info.name();
        String categoryName = info.categoryName() == null ? "" : info.categoryName();
        List<CandidateEntry> entries = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        for (String subnet : recordMapper.selectTagManualSubnets(tagId, includeUserTags, limit)) {
            if (seen.add(subnet)) {
                entries.add(new CandidateEntry(subnet, "IP_TAG", tagName, "", "", tagName, categoryName));
            }
            if (entries.size() >= limit) {
                return entries;
            }
        }
        if (includeSubscriptions && entries.size() < limit) {
            int remaining = limit - entries.size();
            for (String subnet : recordMapper.selectTagSubscriptionSubnets(tagId, remaining)) {
                if (seen.add(subnet)) {
                    entries.add(new CandidateEntry(subnet, "IP_TAG", tagName, "", "", tagName, categoryName));
                }
                if (entries.size() >= limit) {
                    break;
                }
            }
        }
        return entries;
    }

    private List<CandidateEntry> extractFromIpTagCategory(@Nullable Long categoryId, boolean includeUserTags,
                                                          boolean includeSubscriptions, int limit) {
        if (categoryId == null || categoryId <= 0) {
            return List.of();
        }
        List<CandidateEntry> entries = new ArrayList<>();
        for (Long tagId : recordMapper.selectApprovedTagIdsByCategory(categoryId)) {
            int remaining = limit - entries.size();
            if (remaining <= 0) {
                break;
            }
            entries.addAll(extractFromIpTag(tagId, includeUserTags, includeSubscriptions, remaining));
        }
        return entries;
    }

    private static String providerId(IPDenyListRuleProvider provider) {
        if (provider instanceof NamedRuleProvider named && named.getSourceId() != null && !named.getSourceId().isBlank()) {
            return named.getSourceId();
        }
        return provider.getClass().getSimpleName();
    }

    private static String providerDisplayName(IPDenyListRuleProvider provider) {
        if (provider instanceof NamedRuleProvider named && named.getDisplayName() != null && !named.getDisplayName().isBlank()) {
            return named.getDisplayName();
        }
        return providerId(provider);
    }

    private String safeContent(IPDenyListRuleProvider provider) {
        try {
            String content = provider.getContent();
            return content == null ? "" : content;
        } catch (Exception exception) {
            log.debug("Unable to read deny rule provider {}: {}", providerId(provider), exception.getMessage());
            return "";
        }
    }

    private String safeContent(IPAllowListRuleProvider provider) {
        try {
            String content = provider.getContent();
            return content == null ? "" : content;
        } catch (Exception exception) {
            log.debug("Unable to read allow rule provider {}: {}", provider.getClass().getSimpleName(), exception.getMessage());
            return "";
        }
    }

    private static String stripComment(String line) {
        String trimmed = line.trim();
        int hash = trimmed.indexOf('#');
        if (hash >= 0) {
            trimmed = trimmed.substring(0, hash).trim();
        }
        return trimmed;
    }

    private static String shortModuleName(String moduleName) {
        return moduleName.startsWith(MODULE_PREFIX) ? moduleName.substring(MODULE_PREFIX.length()) : moduleName;
    }

    private static @Nullable Long parseLong(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
