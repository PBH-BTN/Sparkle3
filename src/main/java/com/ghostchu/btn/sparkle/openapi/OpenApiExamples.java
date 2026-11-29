package com.ghostchu.btn.sparkle.openapi;

import com.fasterxml.jackson.core.type.TypeReference;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class OpenApiExamples {
    private static final List<String> REQUEST_EXAMPLE_FILES = List.of(
            "openapi-admin-config-examples.json", "openapi-admin-operations-examples.json");
    // An XZ archive containing two lines of CSV, and a one-pixel grayscale JPEG.
    private static final String CSV_ARCHIVE = "/Td6WFoAAATm1rRGAgAhARYAAAB0L+WjAQAZZGF5LGJ5dGVzCjIw"
            + "MjYtMDYtMDEsMTAyNAoAAABYPPuuGPezogABMhogGJQwH7bzfQEAAAAABFla";
    private static final String AVATAR = "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQN"
            + "DAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCAABAAEBAREA"
            + "/8QAFAABAAAAAAAAAAAAAAAAAAAAAP/EABQQAQAAAAAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AP//Z";

    private OpenApiExamples() {
    }

    static void customize(OpenAPI document) {
        var values = new OpenApiExampleValues(document.getComponents().getSchemas());
        var requests = readRequestExamples();
        document.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
            var requestExample = requests.get(method.name().toLowerCase(Locale.ROOT) + " " + path);
            documentOperation(path, operation, values, requestExample);
        }));
    }

    private static Map<String, Object> readRequestExamples() {
        Map<String, Object> examples = new LinkedHashMap<>();
        for (String file : REQUEST_EXAMPLE_FILES) {
            try (var content = new ClassPathResource(file).getInputStream()) {
                Map<String, Object> payloads = Json31.mapper().readValue(content, new TypeReference<>() {});
                payloads.forEach((operation, example) -> {
                    if (examples.putIfAbsent(operation, example) != null) {
                        throw new IllegalStateException("Duplicate OpenAPI request example: " + operation);
                    }
                });
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot load OpenAPI request examples from " + file, e);
            }
        }
        return examples;
    }

    private static void documentOperation(String path, Operation operation, OpenApiExampleValues values, Object requestExample) {
        if (operation.getParameters() != null) {
            operation.getParameters().forEach(parameter -> {
                if (parameter.getExample() == null && empty(parameter.getExamples())) {
                    Object example = parameterValue(path, parameter.getName());
                    parameter.setExample(example != null ? example : values.value(parameter.getSchema(), parameter.getName(), true));
                }
            });
        }
        if (operation.getRequestBody() != null) {
            var content = operation.getRequestBody().getContent();
            if (requestExample != null) {
                var json = content.get("application/json");
                if (json == null) throw new IllegalStateException("No JSON request body for " + operation.getOperationId());
                json.addExamples("request", new Example().summary("Example request").value(requestExample));
            }
            documentContent(content, values, true, null, null);
        } else if (requestExample != null) {
            throw new IllegalStateException("No request body for " + operation.getOperationId());
        }
        operation.getResponses().forEach((status, response) -> {
            documentContent(response.getContent(), values, false, status, response.getDescription());
            if (response.getHeaders() != null) {
                response.getHeaders().forEach((name, header) -> {
                    if (header.getExample() == null && empty(header.getExamples())) {
                        var schema = header.getSchema();
                        Object sample = values.value(schema, name, false);
                        header.setExample(schema != null && schema.getExampleSetFlag() ? sample
                                : headerValue(status, name, header.getDescription(), sample));
                    }
                });
            }
        });
    }

    private static void documentContent(Content content, OpenApiExampleValues values, boolean request,
                                        String status, String description) {
        if (content == null) return;
        content.forEach((mime, media) -> {
            if (media.getExample() != null || !empty(media.getExamples()) || media.getSchema() == null) return;
            var schema = media.getSchema();
            if ("binary".equals(schema.getFormat())) {
                media.addExamples("binaryBody", binaryExample(mime, status));
                return;
            }
            if (("#/components/schemas/" + OpenApiConfiguration.ERROR_SCHEMA).equals(schema.get$ref())) {
                var envelope = new LinkedHashMap<String, Object>();
                envelope.put("success", false);
                envelope.put("message", description);
                envelope.put("data", null);
                media.addExamples("error", new Example().summary("Illustrative error response").value(envelope));
                return;
            }
            var variants = schema.getOneOf();
            if (variants == null || variants.isEmpty()) variants = schema.getAnyOf();
            if (variants != null && !variants.isEmpty()) {
                addVariants(variants, media, values, request);
                return;
            }
            Object sample = values.value(schema, "body", request);
            media.addExamples("illustration", new Example().summary("Illustrative payload generated from the schema")
                    .value(sample == null && !OpenApiExampleValues.permitsNull(schema) ? Map.of() : sample));
        });
    }

    private static Example binaryExample(String mime, String status) {
        var example = new Example().summary("Sample binary body")
                .description("The server sends raw bytes. The embedded example uses a data URL to carry the sample bytes.");
        if ("application/x-xz".equals(mime)) {
            String sample = CSV_ARCHIVE;
            if ("206".equals(status)) {
                var bytes = java.util.Base64.getDecoder().decode(sample);
                sample = java.util.Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(bytes, 32));
                example.setDescription("The first 32 compressed bytes of the complete sample archive.");
            }
            return example.externalValue("data:" + mime + ";base64," + sample);
        }
        if ("image/jpeg".equals(mime)) return example.externalValue("data:" + mime + ";base64," + AVATAR);
        return example.value("Binary " + mime + " body");
    }

    private static void addVariants(List<io.swagger.v3.oas.models.media.Schema> variants,
                                    io.swagger.v3.oas.models.media.MediaType media,
                                    OpenApiExampleValues values, boolean request) {
        for (int i = 0; i < variants.size(); i++) {
            var variant = variants.get(i);
            media.addExamples("variant" + (i + 1), new Example()
                    .summary(variant.getDescription() == null ? "Payload variant " + (i + 1) : variant.getDescription())
                    .value(values.value(variant, "body", request)));
        }
    }

    private static Object parameterValue(String path, String name) {
        if (path.equals("/api/admin/btn/groups/{group}") && name.equals("group")) return "reporting";
        if (path.equals("/api/admin/modules/{id}") && name.equals("id")) return "points-dynamic";
        if (path.startsWith("/api/admin/memberships") && name.equals("provider")) return "AFDIAN";
        if (path.startsWith("/api/ui/memberships") && name.equals("provider")) return "afdian";
        if (path.startsWith("/api/admin/storage/hypertables/")) {
            if (name.equals("schema")) return "public";
            if (name.equals("table")) return "ban_history";
        }
        return null;
    }

    private static Object headerValue(String status, String name, String description, Object fallback) {
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "www-authenticate" -> "Bearer error=\"invalid_token\"";
            case "content-range" -> status.equals("416") ? "bytes */2048" : "bytes 0-1023/2048";
            case "vary" -> "Cookie, Authorization";
            case "etag" -> "\"example-revision\"";
            case "content-disposition" -> "attachment; filename=\"sparkle-export.csv.xz\"";
            case "set-cookie" -> description != null && description.contains("XSRF-TOKEN")
                    ? "XSRF-TOKEN=example; Path=/" : "SESSION=example; Path=/; HttpOnly";
            case "retry-after" -> fallback instanceof Number ? 60 : "60";
            case "x-btn-contentversion" -> "example-revision";
            default -> fallback;
        };
    }

    private static boolean empty(Map<?, ?> map) {
        return map == null || map.isEmpty();
    }
}
