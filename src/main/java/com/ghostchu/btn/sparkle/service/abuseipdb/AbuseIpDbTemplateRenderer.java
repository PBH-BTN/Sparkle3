package com.ghostchu.btn.sparkle.service.abuseipdb;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders AbuseIPDB report comment templates using safe {{placeholder}} substitution.
 */
@Component
public class AbuseIpDbTemplateRenderer {
    public static final int MAX_COMMENT_LENGTH = 1_024;
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*}}");

    public record PlaceholderSpec(
            @Schema(description = "Placeholder token name without braces.") String name,
            @Schema(description = "Placeholder token ready to insert.") String token,
            @Schema(description = "Sample value used in live previews.") String sampleValue
    ) {
    }

    private static final List<PlaceholderSpec> PLACEHOLDERS = List.of(
            new PlaceholderSpec("ip", "{{ip}}", "203.0.113.42"),
            new PlaceholderSpec("sourceType", "{{sourceType}}", "rule"),
            new PlaceholderSpec("ruleName", "{{ruleName}}", "ProgressCheatBlocker"),
            new PlaceholderSpec("ruleCategory", "{{ruleCategory}}", "overdownload"),
            new PlaceholderSpec("tagName", "{{tagName}}", "Malicious-Datacenter"),
            new PlaceholderSpec("tagCategory", "{{tagCategory}}", "Risk"),
            new PlaceholderSpec("banCount", "{{banCount}}", "18"),
            new PlaceholderSpec("banWindow", "{{banWindow}}", "24h"),
            new PlaceholderSpec("distinctApps", "{{distinctApps}}", "7"),
            new PlaceholderSpec("topModules", "{{topModules}}", "ProgressCheatBlocker, MultiDialingBlocker"),
            new PlaceholderSpec("topClients", "{{topClients}}", "Xunlei 0.0.1.9"),
            new PlaceholderSpec("asn", "{{asn}}", "AS64512"),
            new PlaceholderSpec("country", "{{country}}", "CN"),
            new PlaceholderSpec("firstSeen", "{{firstSeen}}", "2026-12-28T01:00:00Z"),
            new PlaceholderSpec("lastSeen", "{{lastSeen}}", "2026-12-29T00:10:00Z"),
            new PlaceholderSpec("reportedAt", "{{reportedAt}}", "2026-12-29T00:15:00Z")
    );

    public List<PlaceholderSpec> placeholders() {
        return PLACEHOLDERS;
    }

    public String render(@Nullable String template, TemplateContext context) {
        String source = (template == null || template.isBlank())
                ? AbuseIpDbSettingsService.DEFAULT_TEMPLATE_TEXT
                : template;
        Map<String, String> values = toMap(context);
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(source);
        StringBuilder out = new StringBuilder(source.length() + 64);
        while (matcher.find()) {
            String key = matcher.group(1);
            String replacement = values.getOrDefault(key, "");
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return sanitize(out.toString());
    }

    public String renderSample(@Nullable String template) {
        Map<String, String> samples = new LinkedHashMap<>();
        for (PlaceholderSpec spec : PLACEHOLDERS) {
            samples.put(spec.name(), spec.sampleValue());
        }
        String source = (template == null || template.isBlank())
                ? AbuseIpDbSettingsService.DEFAULT_TEMPLATE_TEXT
                : template;
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(source);
        StringBuilder out = new StringBuilder(source.length() + 64);
        while (matcher.find()) {
            String key = matcher.group(1);
            matcher.appendReplacement(out, Matcher.quoteReplacement(samples.getOrDefault(key, "")));
        }
        matcher.appendTail(out);
        return sanitize(out.toString());
    }

    public static String sanitize(@Nullable String text) {
        if (text == null) {
            return "";
        }
        String cleaned = text
                .replaceAll("[\\r\\n\\t]+", " ")
                .replaceAll("\\p{Cntrl}", "")
                .replaceAll(" {2,}", " ")
                .trim();
        if (cleaned.length() > MAX_COMMENT_LENGTH) {
            return cleaned.substring(0, MAX_COMMENT_LENGTH - 1).trim() + "…";
        }
        return cleaned;
    }

    private Map<String, String> toMap(TemplateContext ctx) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("ip", safe(ctx.ip()));
        map.put("sourceType", safe(ctx.sourceType()));
        map.put("ruleName", safe(ctx.ruleName()));
        map.put("ruleCategory", safe(ctx.ruleCategory()));
        map.put("tagName", safe(ctx.tagName()));
        map.put("tagCategory", safe(ctx.tagCategory()));
        map.put("banCount", String.valueOf(Math.max(0, ctx.banCount())));
        map.put("banWindow", safe(ctx.banWindow()));
        map.put("distinctApps", String.valueOf(Math.max(0, ctx.distinctApps())));
        map.put("topModules", ctx.topModules() == null ? "" : String.join(", ", ctx.topModules()));
        map.put("topClients", ctx.topClients() == null ? "" : String.join(", ", ctx.topClients()));
        map.put("asn", safe(ctx.asn()));
        map.put("country", safe(ctx.country()));
        map.put("firstSeen", formatTime(ctx.firstSeen()));
        map.put("lastSeen", formatTime(ctx.lastSeen()));
        map.put("reportedAt", formatTime(ctx.reportedAt() == null ? OffsetDateTime.now(ZoneOffset.UTC) : ctx.reportedAt()));
        return map;
    }

    private static String safe(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    private static String formatTime(@Nullable OffsetDateTime time) {
        return time == null ? "" : time.withOffsetSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public record TemplateContext(
            String ip,
            String sourceType,
            String ruleName,
            String ruleCategory,
            String tagName,
            String tagCategory,
            long banCount,
            String banWindow,
            long distinctApps,
            List<String> topModules,
            List<String> topClients,
            String asn,
            String country,
            @Nullable OffsetDateTime firstSeen,
            @Nullable OffsetDateTime lastSeen,
            @Nullable OffsetDateTime reportedAt
    ) {
    }
}
