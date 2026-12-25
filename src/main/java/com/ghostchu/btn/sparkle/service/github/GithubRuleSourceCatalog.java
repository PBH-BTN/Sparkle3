package com.ghostchu.btn.sparkle.service.github;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.TagInfo;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.UserTagOption;
import com.ghostchu.btn.sparkle.mapper.IpTagMapper;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
import com.ghostchu.btn.sparkle.service.btnability.IPAllowListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPDenyListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.IPPermissiveListRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.NamedRuleProvider;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class GithubRuleSourceCatalog {
    public static final String KIND_IP_TAG = "IP_TAG";
    public static final String IP_TAG_SOURCE_PREFIX = "ip-tag:";

    public record Definition(
            String id,
            String beanName,
            String kind,
            String defaultFileName,
            @Nullable String label
    ) {
        public Definition(String id, String beanName, String kind, String defaultFileName) {
            this(id, beanName, kind, defaultFileName, null);
        }
    }

    public record Content(
            String sourceId,
            @Nullable String version,
            @Nullable String content
    ) {
    }

    private static final List<Definition> DEFINITIONS = List.of(
            new Definition("manual-rules", "ruleServiceImpl", "DENY", "manual-rules.txt"),
            new Definition("untrusted-vote", "analyseRuleUnTrustVoteServiceImpl", "DENY",
                    "untrusted-ips.txt"),
            new Definition("overdownload", "analyseRuleOverDownloadServiceImpl", "DENY",
                    "overdownload-ips.txt"),
            new Definition("concurrent-download", "analyseRuleConcurrentDownloadServiceImpl", "DENY",
                    "concurrent-downloads-ips.txt"),
            new Definition("mass-download", "analyseMassDownloadServiceImpl", "DENY",
                    "mass-download-ips.txt"),
            new Definition("random-identity", "analyseRandomIdentityServiceImpl", "DENY",
                    "random-identity.txt"),
            new Definition("rain000-identity", "analyseRain000IdentityServiceImpl", "DENY",
                    "rain0.0.0.txt"),
            new Definition("gopeeddev-identity", "analyseGopeedDevIdentityServiceImpl", "DENY",
                    "gopeeddev.txt"),
            new Definition("datacenter-highrisk", "analyseDatacenterHighRiskServiceImpl", "DENY",
                    "datacenter-highrisk.txt"),
            new Definition("geoip-city-blacklist", "geoIpCityBlacklistService", "DENY",
                    "geoip-city-blacklist.txt"),
            new Definition("btnbypass-userapps", "analyseBtnBypassServiceImpl", "ALLOW",
                    "btnbypass-allowlist.txt"),
            new Definition("manual-allow-rules", "manualIpAllowListRuleProvider", "ALLOW",
                    "manual-allow-rules.txt"),
            new Definition("manual-permissive-rules", "manualIpPermissiveListRuleProvider", "PERMISSIVE",
                    "manual-permissive-rules.txt"),
            new Definition("geoip-permissive", "geoIpPermissiveService", "PERMISSIVE",
                    "geoip-permissive.txt")
    );

    private final Map<String, Definition> definitionsById;
    private final Map<String, IPDenyListRuleProvider> denyProviders;
    private final Map<String, IPAllowListRuleProvider> allowProviders;
    private final Map<String, IPPermissiveListRuleProvider> permissiveProviders;
    private final @Nullable IpTagMapper ipTagMapper;
    @Autowired(required = false)
    private @Nullable RuleProviderRegistry ruleProviderRegistry;

    public GithubRuleSourceCatalog(
            Map<String, IPDenyListRuleProvider> denyProviders,
            Map<String, IPAllowListRuleProvider> allowProviders,
            Map<String, IPPermissiveListRuleProvider> permissiveProviders
    ) {
        this(denyProviders, allowProviders, permissiveProviders, null);
    }

    @Autowired
    public GithubRuleSourceCatalog(
            Map<String, IPDenyListRuleProvider> denyProviders,
            Map<String, IPAllowListRuleProvider> allowProviders,
            Map<String, IPPermissiveListRuleProvider> permissiveProviders,
            @Autowired(required = false) @Nullable IpTagMapper ipTagMapper
    ) {
        this.denyProviders = denyProviders;
        this.allowProviders = allowProviders;
        this.permissiveProviders = permissiveProviders;
        this.ipTagMapper = ipTagMapper;
        this.definitionsById = DEFINITIONS.stream().collect(Collectors.toUnmodifiableMap(
                Definition::id,
                value -> value
        ));
    }

    public List<Definition> definitions() {
        List<Definition> result = new ArrayList<>(DEFINITIONS);
        if (ruleProviderRegistry != null) {
            appendDynamicPluginDefinitions(result);
        }
        if (ipTagMapper != null) {
            for (UserTagOption tag : ipTagMapper.listApprovedOptions()) {
                result.add(new Definition(
                        IP_TAG_SOURCE_PREFIX + tag.id(),
                        "",
                        KIND_IP_TAG,
                        "ip-tag-" + tag.id() + ".txt",
                        formatTagLabel(tag.categoryName(), tag.name())
                ));
            }
        }
        return List.copyOf(result);
    }

    public Set<String> sourceIds() {
        Set<String> ids = new LinkedHashSet<>(definitionsById.keySet());
        if (ruleProviderRegistry != null) {
            List<Definition> dynamicDefs = new ArrayList<>();
            appendDynamicPluginDefinitions(dynamicDefs);
            for (Definition def : dynamicDefs) {
                ids.add(def.id());
            }
        }
        if (ipTagMapper != null) {
            for (UserTagOption tag : ipTagMapper.listApprovedOptions()) {
                ids.add(IP_TAG_SOURCE_PREFIX + tag.id());
            }
        }
        return Set.copyOf(ids);
    }

    public boolean isAvailable(String sourceId) {
        Long tagId = parseIpTagId(sourceId);
        if (tagId != null) {
            return ipTagMapper != null && ipTagMapper.find(tagId) != null;
        }
        Definition definition = definitionsById.get(sourceId);
        if (definition == null) {
            return findDynamicContent(sourceId) != null;
        }
        return switch (definition.kind()) {
            case "ALLOW" -> allowProviders.containsKey(definition.beanName());
            case "PERMISSIVE" -> permissiveProviders.containsKey(definition.beanName());
            default -> denyProviders.containsKey(definition.beanName());
        };
    }

    public @Nullable Content read(String sourceId) {
        Long tagId = parseIpTagId(sourceId);
        if (tagId != null) {
            return readIpTag(sourceId, tagId);
        }
        Definition definition = definitionsById.get(sourceId);
        if (definition == null) {
            return findDynamicContent(sourceId);
        }
        if ("ALLOW".equals(definition.kind())) {
            IPAllowListRuleProvider provider = allowProviders.get(definition.beanName());
            return provider == null
                    ? null
                    : new Content(sourceId, provider.getVersion(), provider.getContent());
        }
        if ("PERMISSIVE".equals(definition.kind())) {
            IPPermissiveListRuleProvider provider = permissiveProviders.get(definition.beanName());
            return provider == null
                    ? null
                    : new Content(sourceId, provider.getVersion(), provider.getContent());
        }
        IPDenyListRuleProvider provider = denyProviders.get(definition.beanName());
        return provider == null
                ? null
                : new Content(sourceId, provider.getVersion(), provider.getContent());
    }

    public String combineContent(List<String> sourceIds) {
        Set<String> selected = Set.copyOf(sourceIds);
        StringBuilder builder = new StringBuilder();
        for (Definition definition : definitions()) {
            if (!selected.contains(definition.id())) {
                continue;
            }
            Content content = read(definition.id());
            if (content == null || content.content() == null || content.content().isBlank()) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append("\n\n");
            }
            builder.append(content.content().strip());
        }
        return builder.isEmpty() ? "" : builder.append('\n').toString();
    }

    public List<Definition> orderedDefinitions(List<String> sourceIds) {
        Set<String> selected = Set.copyOf(sourceIds);
        return definitions().stream()
                .filter(definition -> selected.contains(definition.id()))
                .toList();
    }

    public Map<String, Definition> definitionsById() {
        Map<String, Definition> result = new LinkedHashMap<>();
        for (Definition definition : definitions()) {
            result.put(definition.id(), definition);
        }
        return result;
    }

    private @Nullable Content readIpTag(String sourceId, long tagId) {
        if (ipTagMapper == null) {
            return null;
        }
        TagInfo tag = ipTagMapper.find(tagId);
        if (tag == null) {
            return null;
        }
        String label = formatTagLabel(tag.categoryName(), tag.name()).replaceAll("\\R", " ");
        List<String> manual = ipTagMapper.activeManualMembers(tagId);
        List<String> subscribed = ipTagMapper.subscribedMembers(tagId);
        StringBuilder builder = new StringBuilder();
        if (manual != null && !manual.isEmpty()) {
            String comment = "# [Sparkle3 IP标签] " + label;
            for (String subnet : manual) {
                if (!builder.isEmpty()) {
                    builder.append('\n');
                }
                builder.append(comment).append('\n').append(subnet);
            }
        }
        if (subscribed != null && !subscribed.isEmpty()) {
            String comment = "# [Sparkle3 IP标签] " + label + " (三方订阅)";
            for (String subnet : subscribed) {
                if (!builder.isEmpty()) {
                    builder.append('\n');
                }
                builder.append(comment).append('\n').append(subnet);
            }
        }
        return new Content(sourceId, String.valueOf(tag.revision()), builder.toString());
    }

    private static @Nullable Long parseIpTagId(@Nullable String sourceId) {
        if (sourceId == null || !sourceId.startsWith(IP_TAG_SOURCE_PREFIX)) {
            return null;
        }
        try {
            long id = Long.parseLong(sourceId.substring(IP_TAG_SOURCE_PREFIX.length()));
            return id > 0 ? id : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private void appendDynamicPluginDefinitions(List<Definition> target) {
        if (ruleProviderRegistry == null) {
            return;
        }
        for (var entry : ruleProviderRegistry.dynamicDenyListProviders()) {
            String id = RuleSubscriptionService.providerSource(entry.provider());
            String label = entry.provider() instanceof NamedRuleProvider named ? named.getDisplayName() : id;
            target.add(new Definition(id, "", "DENY", id + ".txt", label));
        }
        for (var entry : ruleProviderRegistry.dynamicAllowListProviders()) {
            String id = RuleSubscriptionService.providerSource(entry.provider());
            String label = entry.provider() instanceof NamedRuleProvider named ? named.getDisplayName() : id;
            target.add(new Definition(id, "", "ALLOW", id + ".txt", label));
        }
        for (var entry : ruleProviderRegistry.dynamicPermissiveListProviders()) {
            String id = RuleSubscriptionService.providerSource(entry.provider());
            String label = entry.provider() instanceof NamedRuleProvider named ? named.getDisplayName() : id;
            target.add(new Definition(id, "", "PERMISSIVE", id + ".txt", label));
        }
    }

    private @Nullable Content findDynamicContent(String sourceId) {
        if (ruleProviderRegistry == null || sourceId == null) {
            return null;
        }
        for (var entry : ruleProviderRegistry.dynamicDenyListProviders()) {
            if (sourceId.equals(RuleSubscriptionService.providerSource(entry.provider()))) {
                return new Content(sourceId, entry.provider().getVersion(), entry.provider().getContent());
            }
        }
        for (var entry : ruleProviderRegistry.dynamicAllowListProviders()) {
            if (sourceId.equals(RuleSubscriptionService.providerSource(entry.provider()))) {
                return new Content(sourceId, entry.provider().getVersion(), entry.provider().getContent());
            }
        }
        for (var entry : ruleProviderRegistry.dynamicPermissiveListProviders()) {
            if (sourceId.equals(RuleSubscriptionService.providerSource(entry.provider()))) {
                return new Content(sourceId, entry.provider().getVersion(), entry.provider().getContent());
            }
        }
        return null;
    }

    static String formatTagLabel(@Nullable String categoryName, String tagName) {
        if (categoryName != null && !categoryName.isBlank()) {
            return categoryName + "-" + tagName;
        }
        return tagName;
    }
}
