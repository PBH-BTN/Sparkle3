package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Configuration(proxyBeanMethods = false)
class OpenApiFieldDetails {
    private static final Pattern WORD_BOUNDARY = Pattern.compile(
            "(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");
    private static final Map<String, String> FIELDS = Map.ofEntries(
            Map.entry("appId", "The public BTN application identifier used by protocol clients."),
            Map.entry("avatarUrl", "The avatar URL, subject to the account's avatar visibility rules."),
            Map.entry("bannedAt", "When the suspension started. Null when no suspension is reported."),
            Map.entry("bannedReason", "Reason for the reported suspension, when available."),
            Map.entry("createdAt", "When the resource was created."),
            Map.entry("expiresAt", "When the resource expires, if it has a scheduled expiration."),
            Map.entry("fromPeerTraffic", "Bytes received from the remote peer."),
            Map.entry("githubUid", "Numeric user ID assigned by GitHub."),
            Map.entry("historyPartial", "Whether the available history covers only part of the account's lifetime."),
            Map.entry("lastSeenAt", "Most recent recorded activity, if any."),
            Map.entry("nickname", "The account's display name, subject to applicable visibility rules."),
            Map.entry("registerAt", "When the Sparkle account was first registered."),
            Map.entry("toPeerTraffic", "Bytes sent to the remote peer."),
            Map.entry("unbanAt", "Scheduled end of the suspension, if one has been set."),
            Map.entry("updatedAt", "When the resource was last updated."));
    private static final Map<String, String> PAGE_FIELDS = Map.of(
            "records", "Results on the current page.",
            "current", "One-based page number returned by the server.",
            "size", "Maximum number of records on one page.",
            "total", "Total matching records across all pages.",
            "pages", "Total number of available pages.");

    @Bean
    OpenApiCustomizer sparkleFieldDocumentation() {
        return document -> {
            Map<String, Schema> schemas = document.getComponents().getSchemas();
            if (schemas == null) {
                return;
            }
            Set<Schema<?>> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            schemas.values().forEach(schema -> documentFields(schema, visited));
        };
    }

    private void documentFields(Schema<?> schema, Set<Schema<?>> visited) {
        if (schema == null || !visited.add(schema)) {
            return;
        }
        var properties = schema.getProperties();
        if (properties != null) {
            boolean page = properties.keySet().containsAll(PAGE_FIELDS.keySet());
            properties.forEach((name, field) -> {
                if (field.getDescription() == null || field.getDescription().isBlank()) {
                    String summary = page ? PAGE_FIELDS.get(name) : null;
                    field.setDescription(summary == null ? FIELDS.getOrDefault(name, describe(name, field)) : summary);
                }
                documentFields(field, visited);
            });
        }
        documentFields(schema.getItems(), visited);
        if (schema.getAdditionalProperties() instanceof Schema<?> values) {
            documentFields(values, visited);
        }
        if (schema.getAllOf() != null) {
            schema.getAllOf().forEach(part -> documentFields(part, visited));
        }
        if (schema.getAnyOf() != null) {
            schema.getAnyOf().forEach(part -> documentFields(part, visited));
        }
        if (schema.getOneOf() != null) {
            schema.getOneOf().forEach(part -> documentFields(part, visited));
        }
    }

    private String describe(String name, Schema<?> field) {
        String words = WORD_BOUNDARY.matcher(name.replace('_', ' ').replace('-', ' ')).replaceAll(" ");
        if (words.isBlank()) {
            return "Property " + name + ".";
        }
        String label = words.substring(0, 1).toUpperCase(Locale.ROOT) + words.substring(1);
        if ("date-time".equals(field.getFormat())) {
            return label + " as an ISO 8601 date-time.";
        }
        if ("uuid".equals(field.getFormat())) {
            return label + " as a UUID.";
        }
        return label + ".";
    }
}
