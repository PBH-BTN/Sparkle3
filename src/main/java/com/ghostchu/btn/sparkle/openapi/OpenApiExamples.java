package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class OpenApiExamples {
    private OpenApiExamples() {
    }

    static void customize(OpenAPI document) {
        var values = new OpenApiExampleValues(document.getComponents().getSchemas());
        document.getPaths().values().forEach(item ->
                item.readOperations().forEach(operation -> documentOperation(operation, values)));
    }

    private static void documentOperation(Operation operation, OpenApiExampleValues values) {
        if (operation.getParameters() != null) {
            operation.getParameters().forEach(parameter -> {
                if (parameter.getExample() == null && empty(parameter.getExamples())) {
                    parameter.setExample(values.value(parameter.getSchema(), parameter.getName(), true));
                }
            });
        }
        if (operation.getRequestBody() != null) {
            documentContent(operation.getRequestBody().getContent(), values, true, null);
        }
        operation.getResponses().forEach((status, response) -> {
            documentContent(response.getContent(), values, false, response.getDescription());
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
                                        String description) {
        if (content == null) return;
        content.forEach((mime, media) -> {
            if (media.getExample() != null || !empty(media.getExamples()) || media.getSchema() == null) return;
            var schema = media.getSchema();
            if ("binary".equals(schema.getFormat())) {
                media.addExamples("binaryBody", new Example().summary("Binary response")
                        .description("The response body contains raw bytes.")
                        .value("Binary " + mime + " body"));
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
