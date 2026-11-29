package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.media.Schema;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class OpenApiExampleValues {
    private static final String SCHEMA_ROOT = "#/components/schemas/";
    private static final String EXAMPLE_UUID = "27b931f7-6983-49d5-9468-240adef37ab7";
    private static final String EXAMPLE_HASH = "0123456789abcdef".repeat(4);

    private final Map<String, Schema> schemas;

    OpenApiExampleValues(Map<String, Schema> schemas) {
        this.schemas = schemas;
    }

    Object value(Schema<?> schema, String name, boolean request) {
        return value(schema, name, request, new HashSet<>());
    }

    private Object value(Schema<?> schema, String name, boolean request, Set<String> ancestors) {
        if (schema == null) return null;
        if (schema.getExampleSetFlag()) return schema.getExample();
        if (hasValues(schema.getExamples())) return schema.getExamples().getFirst();
        if (schema.getConst() != null) return schema.getConst();
        if (schema.getDefault() != null) return schema.getDefault();
        if (hasValues(schema.getEnum())) {
            return schema.getEnum().stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }

        String ref = schema.get$ref();
        if (ref != null && ref.startsWith(SCHEMA_ROOT)) {
            if (!ancestors.add(ref)) return null;
            try {
                String key = ref.substring(SCHEMA_ROOT.length()).replace("~1", "/").replace("~0", "~");
                return value(schemas.get(key), name, request, ancestors);
            } finally {
                ancestors.remove(ref);
            }
        }

        var alternatives = hasValues(schema.getOneOf()) ? schema.getOneOf() : schema.getAnyOf();
        if (hasValues(alternatives)) return value(alternatives.getFirst(), name, request, ancestors);
        if (hasValues(schema.getAllOf())) {
            Map<String, Object> combined = new LinkedHashMap<>();
            for (Schema<?> part : schema.getAllOf()) {
                Object result = value(part, name, request, ancestors);
                if (result instanceof Map<?, ?> fields) {
                    fields.forEach((key, property) -> combined.put((String) key, property));
                } else {
                    return result;
                }
            }
            return combined;
        }

        String type = type(schema);
        return switch (type) {
            case "object" -> object(schema, request, ancestors);
            case "array" -> array(schema, name, request, ancestors);
            case "integer", "number" -> number(schema, "integer".equals(type));
            case "boolean" -> true;
            case "null", "" -> null;
            default -> string(schema, name);
        };
    }

    private Map<String, Object> object(Schema<?> schema, boolean request, Set<String> ancestors) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (schema.getProperties() != null) {
            schema.getProperties().forEach((name, field) -> {
                boolean hidden = request ? Boolean.TRUE.equals(field.getReadOnly())
                        : Boolean.TRUE.equals(field.getWriteOnly());
                if (!hidden) {
                    Object sample = value(field, name, request, ancestors);
                    boolean required = schema.getRequired() != null && schema.getRequired().contains(name);
                    if (sample != null || required || permitsNull(field)) result.put(name, sample);
                }
            });
        } else if (schema.getAdditionalProperties() instanceof Schema<?> field) {
            Object sample = value(field, "value", request, ancestors);
            if (sample != null || permitsNull(field)) result.put("example", sample);
        }
        return result;
    }

    private List<Object> array(Schema<?> schema, String name, boolean request, Set<String> ancestors) {
        var result = new ArrayList<>();
        int minimum = schema.getMinItems() == null ? 0 : schema.getMinItems();
        if (!Integer.valueOf(0).equals(schema.getMaxItems())) {
            Object sample = value(schema.getItems(), name, request, ancestors);
            int size = Math.max(minimum, sample == null ? 0 : 1);
            for (int i = 0; i < size; i++) result.add(sample);
        }
        return result;
    }

    private static Number number(Schema<?> schema, boolean integer) {
        BigDecimal value = BigDecimal.ONE;
        if (schema.getMinimum() != null) {
            BigDecimal minimum = schema.getMinimum();
            if (Boolean.TRUE.equals(schema.getExclusiveMinimum())) minimum = minimum.add(BigDecimal.ONE);
            value = value.max(minimum);
        }
        if (schema.getMaximum() != null) {
            BigDecimal maximum = schema.getMaximum();
            if (Boolean.TRUE.equals(schema.getExclusiveMaximum())) maximum = maximum.subtract(BigDecimal.ONE);
            value = value.min(maximum);
        }
        if (schema.getExclusiveMinimumValue() != null) {
            value = value.max(schema.getExclusiveMinimumValue().add(BigDecimal.ONE));
        }
        if (schema.getExclusiveMaximumValue() != null) {
            value = value.min(schema.getExclusiveMaximumValue().subtract(BigDecimal.ONE));
        }
        return integer ? value.toBigInteger() : value;
    }

    private static String string(Schema<?> schema, String name) {
        String format = schema.getFormat() == null ? "" : schema.getFormat();
        String sample = switch (format) {
            case "date-time" -> "2026-06-01T12:00:00Z";
            case "date" -> "2026-06-01";
            case "uuid" -> EXAMPLE_UUID;
            case "email" -> "user@example.invalid";
            case "uri" -> "https://example.invalid/";
            case "uri-reference" -> "/example";
            case "byte" -> "ZXhhbXBsZQ==";
            case "ipv4" -> "192.0.2.10";
            case "ipv6" -> "2001:db8::10";
            default -> namedString(name);
        };

        if ("[0-9a-f]{64}".equals(schema.getPattern())) return EXAMPLE_HASH;
        if ("sbt_[A-Za-z0-9_-]{43}".equals(schema.getPattern())) return "sbt_" + "EXAMPLE_".repeat(5) + "000";
        if (schema.getMaxLength() != null && sample.length() > schema.getMaxLength()) {
            sample = sample.substring(0, schema.getMaxLength());
        }
        if (schema.getMinLength() != null && sample.length() < schema.getMinLength()) {
            sample += "0".repeat(schema.getMinLength() - sample.length());
        }
        if (schema.getPattern() != null) {
            var pattern = java.util.regex.Pattern.compile(schema.getPattern());
            for (String candidate : List.of(sample, "42", "0", "-1", "12.50", "0.0", EXAMPLE_HASH)) {
                if (pattern.matcher(candidate).find()) return candidate;
            }
        }
        return sample;
    }

    private static String namedString(String name) {
        String normalized = name.replace("_", "").toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "id", "uid", "userid", "githubuid", "peeruserid", "ownerid", "count", "total", "scorebytes",
                 "scorebytesraw", "balanceraw", "pointsraw", "fixedpointsraw", "dynamicpointsraw", "manualpointsraw" -> "42";
            case "ip", "peerip", "ipv4", "observedip", "remoteip", "ipaddress", "sourceip", "clientip" -> "192.0.2.10";
            case "ipv6" -> "2001:db8::10";
            case "scope", "cidr", "network" -> "192.0.2.0/24";
            case "email", "useremail", "senderemail" -> "user@example.invalid";
            case "format" -> "csv";
            case "language", "locale" -> "en-US";
            case "currency", "basecurrency" -> "USD";
            case "method" -> "GET";
            case "avatarurl", "homepageurl", "url" -> "https://example.invalid/";
            case "infohash", "torrentidentifier" -> "0123456789abcdef0123456789abcdef01234567";
            case "range" -> "bytes=0-1023";
            case "contenttype" -> "application/json";
            case "amount", "amountbase" -> "12.50";
            default -> "example";
        };
    }

    static boolean permitsNull(Schema<?> schema) {
        return Boolean.TRUE.equals(schema.getNullable()) || "null".equals(schema.getType())
                || schema.getTypes() != null && schema.getTypes().contains("null");
    }

    static String type(Schema<?> schema) {
        if (schema.getType() != null) return schema.getType();
        if (schema.getTypes() != null) {
            return schema.getTypes().stream().filter(t -> !"null".equals(t)).sorted().findFirst().orElse("null");
        }
        if (schema.getItems() != null) return "array";
        if (schema.getProperties() != null || schema.getAdditionalProperties() != null) return "object";
        return "";
    }

    private static boolean hasValues(List<?> items) {
        return items != null && !items.isEmpty();
    }
}
