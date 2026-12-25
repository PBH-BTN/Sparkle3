package com.ghostchu.btn.sparkle.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ghostchu.btn.sparkle.mapper.UserAppsHeartbeatMapper;
import com.ghostchu.btn.sparkle.service.btnability.RuleProviderRegistry;
import inet.ipaddr.IPAddress;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class IpQueryLabelService {
    private final IpTagService ipTags;
    private final RulePreviewService rulePreview;
    private final UserAppsHeartbeatMapper heartbeats;
    private final UserPublicProfileService profiles;
    @Autowired(required = false)
    private RuleProviderRegistry ruleProviderRegistry;

    public List<Label> labels(IPAddress network, OffsetDateTime heartbeatSince) {
        var labels = new LinkedHashSet<Label>();
        for (var section : rulePreview.ipSections(true)) {
            for (var entry : section.entries()) {
                if (entry.content() == null || entry.content().lines().noneMatch(line -> matches(network, line))) {
                    continue;
                }
                String builtInName = Label.ruleName(entry.source());
                String dynamicName = builtInName == null && ruleProviderRegistry != null
                        ? ruleProviderRegistry.findDisplayName(entry.source())
                        : null;
                String source = (builtInName != null || dynamicName != null) ? entry.source() : null;
                String labelName = entry.category() != null ? entry.category() : dynamicName;
                labels.add(new Label(section.type(), source, labelName));
                if ("btn-bypass".equals(entry.source())) {
                    labels.add(new Label("btn_bypass", null, null));
                }
            }
        }

        var user = heartbeats.selectLatestUserInScope(network.toCanonicalString(), heartbeatSince);
        if (user != null) {
            String nickname = network.isMultiple() ? null : profiles.publicNickname(user);
            labels.add(new Label("btn_user", null, nickname));
        }
        String address = network.toCanonicalString();
        for (var hit : rulePreview.matchingTags(address)) {
            IRuleService.TAG_TYPES.forEach((list, type) -> {
                if (type.equals(hit.ruleType())) labels.add(new Label(list, "manual", hit.name()));
            });
        }
        for (var tag : ipTags.lookup(List.of(address)).getOrDefault(address, List.of())) {
            labels.add(new Label("ip_tag", null, tag.name(), tag.color()));
        }
        return List.copyOf(labels);
    }

    private static boolean matches(IPAddress network, String rawLine) {
        IpRuleRange range = IpRuleRange.parse(rawLine);
        return range != null && range.overlaps(network);
    }

    public record Label(
            @Schema(description = "Kind of matching rule or BTN membership label.",
                    allowableValues = {"ip_denylist", "ip_allowlist", "ip_permissivelist", "btn_user", "btn_bypass", "ip_tag"}) String type,
            @Schema(description = "Rule source key, such as manual, overdownload or btn-bypass. Null when the label has no rule source.",
                    nullable = true) String source,
            @Schema(description = "Rule category or publicly visible BTN account nickname. Null when unnamed or hidden.",
                    nullable = true) String name,
            @Schema(description = "RGB hex color for IP tags", nullable = true) String color
    ) {
        public Label(String type, String source, String name) {
            this(type, source, name, null);
        }

        @JsonIgnore
        public String text() {
            return switch (type) {
                case "ip_tag" -> name;
                case "btn_bypass" -> "BTN Bypass";
                case "btn_user" -> name == null || name.isBlank() ? "BTN用户" : "BTN用户->" + name;
                default -> (switch (type) {
                    case "ip_allowlist" -> "IP 允许列表";
                    case "ip_permissivelist" -> "IP 宽容列表";
                    default -> "IP 黑名单";
                }) + "->" + (name == null || name.isBlank()
                        ? Objects.requireNonNullElse(ruleName(source), "动态生成规则") : name);
            };
        }

        static String ruleName(String source) {
            return switch (source) {
                case "manual" -> "手动规则";
                case "overdownload" -> "过量下载分析";
                case "untrusted-vote" -> "不可信投票分析";
                case "concurrent-download" -> "并发下载分析";
                case "random-identity" -> "随机身份分析";
                case "rain000-identity" -> "Rain 0.0.0 身份分析";
                case "gopeeddev-identity" -> "Gopeed dev 身份分析";
                case "datacenter-high-risk" -> "高风险数据中心分析";
                case "geoip-city-blacklist" -> "GeoIP 城市黑名单";
                case "geoip-permissive" -> "GeoIP 宽容列表";
                case "mass-download-monitor" -> "大量下载监测模块";
                case "btn-bypass" -> "BTN Bypass 用户应用";
                case null, default -> null;
            };
        }
    }
}
