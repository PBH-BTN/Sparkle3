package com.ghostchu.btn.sparkle.openapi;

import com.fasterxml.jackson.databind.JavaType;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.models.Operation;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.AnnotatedElement;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;

/** Bridges OpenAPI annotations that need extra handling with the current Springdoc version. */
final class OpenApiSourceAnnotations {
    private static final String SOURCE_SECURITY = "x-sparkle-source-security";

    private OpenApiSourceAnnotations() {
    }

    static Operation customizeOperation(Operation operation, HandlerMethod handler) {
        var method = handler.getMethod();
        var direct = security(method);
        if (direct.isEmpty()) {
            var annotation = method.getAnnotation(io.swagger.v3.oas.annotations.Operation.class);
            if (annotation != null) direct = Arrays.asList(annotation.security());
        }
        if (direct.isEmpty()) {
            direct = security(handler.getBeanType());
        }
        if (!direct.isEmpty()) {
            // Springdoc adds security again while completing the handler tags. Apply the complete
            // requirements once that pass has finished so combined schemes stay together.
            operation.addExtension(SOURCE_SECURITY, direct.stream().map(OpenApiSourceAnnotations::requirement).toList());
        }
        return operation;
    }

    static void applySecurity(Operation operation) {
        var extensions = operation.getExtensions();
        if (extensions == null) return;
        if (extensions.remove(SOURCE_SECURITY) instanceof List<?> source) {
            operation.setSecurity(source.stream().map(io.swagger.v3.oas.models.security.SecurityRequirement.class::cast).toList());
        }
    }

    static void normalizeParameterEnums(Operation operation) {
        if (operation.getParameters() == null) return;
        operation.getParameters().forEach(parameter -> normalizeNumericEnum(parameter.getSchema()));
    }

    static void normalizeModelEnums(io.swagger.v3.oas.models.media.Schema<?> schema) {
        normalizeNumericEnum(schema);
        if (schema.getProperties() != null) {
            schema.getProperties().values().forEach(OpenApiSourceAnnotations::normalizeModelEnums);
        }
        if (schema.getItems() != null) normalizeModelEnums(schema.getItems());
    }

    @SuppressWarnings("unchecked")
    private static void normalizeNumericEnum(io.swagger.v3.oas.models.media.Schema<?> schema) {
        if (schema == null || schema.getEnum() == null) return;
        String type = OpenApiExampleValues.type(schema);
        if (!"integer".equals(type) && !"number".equals(type)) return;

        // Swagger's allowableValues annotation represents numeric literals as strings.
        List<?> values = schema.getEnum();
        if (!values.stream().anyMatch(String.class::isInstance)) return;
        var normalized = new java.util.ArrayList<Object>(values.size());
        for (Object value : values) {
            if (value instanceof String literal) {
                normalized.add("integer".equals(type) ? new BigInteger(literal) : new BigDecimal(literal));
            } else {
                normalized.add(value);
            }
        }
        ((io.swagger.v3.oas.models.media.Schema<Object>) schema).setEnum(normalized);
    }

    private static List<SecurityRequirement> security(AnnotatedElement source) {
        return List.copyOf(AnnotatedElementUtils.findMergedRepeatableAnnotations(source, SecurityRequirement.class));
    }

    private static io.swagger.v3.oas.models.security.SecurityRequirement requirement(SecurityRequirement annotation) {
        var entry = new io.swagger.v3.oas.models.security.SecurityRequirement();
        if (!annotation.name().isBlank()) entry.addList(annotation.name(), List.of(annotation.scopes()));
        for (var scheme : annotation.combine()) {
            entry.addList(scheme.name(), List.of(scheme.scopes()));
        }
        return entry;
    }

    static io.swagger.v3.oas.models.media.Schema<?> resolveEnum(AnnotatedType type, ModelConverterContext context,
                                                                Iterator<ModelConverter> chain) {
        if (!chain.hasNext()) return null;
        var schema = chain.next().resolve(type, context, chain);
        Class<?> rawType = switch (type.getType()) {
            case Class<?> candidate -> candidate;
            case JavaType candidate -> candidate.getRawClass();
            case null, default -> null;
        };
        if (schema == null || rawType == null || !rawType.isEnum()) return schema;
        var descriptions = new LinkedHashMap<String, String>();
        for (var constant : rawType.getFields()) {
            if (!constant.isEnumConstant()) continue;
            var annotation = constant.getAnnotation(Schema.class);
            if (annotation == null || annotation.description().isBlank()) continue;
            try {
                var wireValue = Json31.mapper().valueToTree(constant.get(null));
                descriptions.put(wireValue.asText(), annotation.description());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot read documented enum " + rawType.getName(), e);
            }
        }
        if (!descriptions.isEmpty()) {
            String ref = schema.get$ref();
            var destination = ref == null ? schema : context.getDefinedModels().get(ref.substring(ref.lastIndexOf('/') + 1));
            if (destination != null) destination.addExtension("x-enumDescriptions", descriptions);
        }
        return schema;
    }
}
