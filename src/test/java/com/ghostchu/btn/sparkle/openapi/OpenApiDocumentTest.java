package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.core.util.Json31;
import io.swagger.v3.core.util.Yaml31;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.configuration.SpringDocSecurityConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.objenesis.SpringObjenesis;
import org.springframework.stereotype.Controller;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(OpenApiDocumentTest.MvcDocumentation.class)
class OpenApiDocumentTest {
    private static final Set<String> OPENAPI_METHODS = Set.of("get", "post", "put", "patch", "delete", "head", "options", "trace");
    private static JsonNode document;

    @BeforeAll
    static void loadDocuments(WebApplicationContext context) throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).build();
        byte[] json = mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        byte[] yaml = mvc.perform(get("/v3/api-docs.yaml"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        document = new ObjectMapper().readTree(json);
        var yamlTree = Yaml31.mapper().readTree(yaml);
        assertThat(yamlTree).isEqualTo(Json31.mapper().readTree(json));
        assertThat(document.path("openapi").asText()).startsWith("3.1.");

        String exportDirectory = System.getProperty("sparkle.openapi.output");
        if (exportDirectory != null) {
            Path directory = Files.createDirectories(Path.of(exportDirectory));
            Files.write(directory.resolve("openapi.json"), json);
            Files.write(directory.resolve("openapi.yaml"), yaml);
            OpenApiHtmlExport.write(directory.resolve("openapi.html"), json,
                    Path.of(System.getProperty("sparkle.openapi.viewer")));
        }
    }

    @Test
    void coversEveryMappedApiOperation(WebApplicationContext context) {
        var registry = context.getBean(RequestMappingHandlerMapping.class);
        var paths = document.path("paths");
        var expected = new HashSet<String>();
        registry.getHandlerMethods().forEach((mapping, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("com.ghostchu.btn.sparkle.controller")) {
                return;
            }
            for (String path : mapping.getPatternValues()) {
                if (!isApiPath(path)) {
                    continue;
                }
                assertThat(handler.getMethod().getAnnotation(io.swagger.v3.oas.annotations.Operation.class))
                        .as("Source OpenAPI annotation on %s", handler.getShortLogMessage()).isNotNull();
                expected.add(path);
                var methods = mapping.getMethodsCondition().getMethods();
                if (methods.isEmpty()) {
                    assertThat(paths.path(path).path("get").isObject()).as("GET %s", path).isTrue();
                    assertThat(paths.path(path).path("post").isObject()).as("POST %s", path).isTrue();
                }
                for (RequestMethod method : methods) {
                    String verb = method.name().toLowerCase(Locale.ROOT);
                    assertThat(paths.path(path).path(verb).isObject()).as("%s %s", verb, path).isTrue();
                }
            }
        });
        expected.addAll(List.of("/api/ui/logout", "/oauth2/authorization/github", "/login/oauth2/code/github",
                "/oauth2/relay/start", "/oauth2/relay/export", "/oauth2/relay/finish"));
        assertThat(paths.propertyNames()).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void documentsSignaturesAndDistinctAuthenticationRules() {
        var paths = document.path("paths");
        var token = paths.path("/api/ui/api-tokens").path("post");
        assertThat(token.at("/security/0/UserApiToken").isArray()).isTrue();
        assertThat(token.at("/security/1/GitHubSession").isArray()).isTrue();
        assertThat(token.at("/security/1/CsrfHeader").isArray()).isTrue();
        assertThat(token.at("/responses/201/content/application~1json/schema/$ref").asText())
                .contains("Created");
        assertThat(token.at("/responses/409/content/application~1json/schema/$ref").asText())
                .isEqualTo("#/components/schemas/ApiError");
        assertThat(paths.path("/api/ui/api-tokens/{id}").path("delete")
                .at("/responses/204/content").isMissingNode()).isTrue();

        var webhook = paths.path("/api/integrations/memberships/{provider}").path("post");
        assertThat(webhook.path("requestBody").path("content").propertyNames())
                .containsExactlyInAnyOrder("application/json", "application/x-www-form-urlencoded");
        assertThat(webhook.path("security").toString()).doesNotContain("UserApiToken");
        assertThat(paths.path("/api/ui/registration").path("post").path("security").toString())
                .contains("GitHubSession", "CsrfHeader").doesNotContain("UserApiToken");
        assertThat(paths.path("/ping/heartbeat").path("post").path("security").toString())
                .contains("BtnAppId", "BtnAppSecret").doesNotContain("UserApiToken");
        assertThat(paths.path("/api/admin/rules").path("get").path("description").asText())
                .contains("administrator or moderator");
        assertThat(paths.path("/api/admin/users").path("get").path("description").asText())
                .contains("an administrator.");
        assertThat(paths.path("/api/admin/users/moderation/{id}/ban").path("post").path("description").asText())
                .contains("administrator or moderator");
        assertThat(paths.path("/api/admin/ban-submissions").path("get").path("description").asText())
                .contains("administrator or moderator");
        assertThat(paths.path("/api/admin/ban-submissions").path("delete").path("description").asText())
                .contains("administrator or moderator");
        assertThat(paths.path("/api/admin/tasks/{id}/run").path("post").path("description").asText())
                .contains("Requires an administrator.");
        assertThat(paths.path("/ping/ruleIpDenylist").path("get").at("/responses/204/headers/X-BTN-ContentVersion").isObject())
                .isTrue();
        assertThat(paths.path("/api/ui/exports/{id}/download").path("get")
                .at("/responses/206/content/application~1x-xz/schema/format").asText()).isEqualTo("binary");
    }

    @Test
    void banLadderExposesOnlyRankingReadsOutsideAdminRoutes() {
        var paths = document.path("paths");
        for (String operation : List.of("query", "export/{id}")) {
            var endpoint = paths.path("/api/ui/ban-ladder/" + operation).path("post");
            assertThat(endpoint.path("responses").has("401")).isTrue();
            assertThat(endpoint.path("description").asText()).doesNotContain("Requires an administrator");
        }
        assertThat(paths.has("/api/ui/ban-ladder/rules")).isFalse();
        for (String suffix : List.of("", "/coverage", "/{id}")) {
            assertThat(paths.path("/api/admin/ban-ranking/rules" + suffix).path("post").path("description").asText())
                    .contains("Requires an administrator or moderator.");
        }
    }

    @Test
    void hasUniqueOperationIdsAndResolvableSchemaReferences() {
        var operationIds = new HashSet<String>();
        document.path("paths").properties().forEach(path -> path.getValue().properties().forEach(entry -> {
            if (!OPENAPI_METHODS.contains(entry.getKey())) {
                return;
            }
            var operation = entry.getValue();
            var label = entry.getKey() + " " + path.getKey();
            assertThat(operation.path("summary").asText()).as(label).isNotBlank();
            assertThat(operation.path("description").asText()).as(label).isNotBlank();
            assertThat(operation.path("responses").isEmpty()).as(label).isFalse();
            String id = operation.path("operationId").asText();
            assertThat(id).as(label).isNotBlank();
            assertThat(operationIds.add(id)).as("Operation ID %s", id).isTrue();
        }));
        assertReferencesResolve(document);
    }

    @Test
    void everyDocumentedPayloadHasAnExampleAndEveryOperationHasBehaviorNotes() {
        var incomplete = new java.util.ArrayList<String>();
        document.path("paths").properties().forEach(path -> path.getValue().properties().forEach(entry -> {
            if (!OPENAPI_METHODS.contains(entry.getKey())) return;
            var operation = entry.getValue();
            String label = entry.getKey().toUpperCase(Locale.ROOT) + " " + path.getKey();
            String summary = operation.path("summary").asText();
            String specific = operation.path("description").asText()
                    .replaceFirst("^" + java.util.regex.Pattern.quote(summary) + "\\.?\\s*", "")
                    .replaceAll("Requires an administrator(?: or moderator)?\\.\\s*", "")
                    .replaceAll("BTN clients should send the application headers\\. Legacy clients also support the appId and appSecret pair or the installationId query parameter\\.\\s*", "");
            if (specific.isBlank()) incomplete.add(label + " has no operation-specific behavior notes");
            var request = operation.path("requestBody").path("content");
            requireContentExamples(request, label + " request", incomplete);
            request.properties().forEach(media -> {
                if (media.getValue().path("examples").has("illustration")) {
                    incomplete.add(label + " request has no operation-specific example for " + media.getKey());
                }
            });
            operation.path("responses").properties().forEach(response -> {
                String status = label + " response " + response.getKey();
                if (response.getValue().path("description").asText().isBlank()) incomplete.add(status + " has no description");
                requireContentExamples(response.getValue().path("content"), status, incomplete);
            });
        }));
        assertThat(incomplete).isEmpty();
    }

    @Test
    void everyComponentFieldHasADescription() {
        document.at("/components/schemas").properties().forEach(schema ->
                assertFieldDescriptions(schema.getValue(), schema.getKey()));
    }

    private static void assertFieldDescriptions(JsonNode schema, String label) {
        schema.path("properties").properties().forEach(field -> {
            String fieldLabel = label + "." + field.getKey();
            assertThat(field.getValue().path("description").asText()).as(fieldLabel).isNotBlank();
            assertFieldDescriptions(field.getValue(), fieldLabel);
        });
        for (String key : List.of("items", "additionalProperties")) {
            if (schema.path(key).isObject()) assertFieldDescriptions(schema.path(key), label + " " + key);
        }
        for (String key : List.of("anyOf", "allOf", "oneOf")) {
            schema.path(key).forEach(part -> assertFieldDescriptions(part, label + " " + key));
        }
    }

    @Test
    void documentsPeerSearchModesGeoIpAndLosslessNumbers() {
        var schemas = document.path("components").path("schemas");
        var geo = schemaByName(schemas, "GeoIpFilter").path("properties");
        assertThat(geo.propertyNames()).containsExactlyInAnyOrder(
                "countryIso", "cityIso", "asNumber", "isp", "netType");
        for (String name : List.of("BanHistoryQueryDto", "SwarmTrackerQueryDto", "ClientDiscoveryQueryDto")) {
            var fields = schemaByName(schemas, name).path("properties");
            for (String mode : List.of("peerIdMatchMode", "peerClientNameMatchMode")) {
                assertThat(fields.path(mode).path("enum").toString()).contains("PREFIX", "CONTAINS");
            }
            if (!name.equals("ClientDiscoveryQueryDto")) {
                assertThat(resolveSchema(fields.path("geoIp")).path("properties")).isEqualTo(geo);
                assertThat(fields.at("/torrentId/type").toString()).contains("integer", "string");
            }
        }
    }

    @Test
    void examplesAndSchemasDocumentImportantWireConventions() {
        var schemas = document.path("components").path("schemas");
        assertThat(schemaByName(schemas, "BanHistoryDto").path("properties").path("peer_ip").path("type").toString())
                .contains("string").doesNotContain("object");
        var windows = resolveSchema(schemaByName(schemas, "HomeStats").at("/properties/banHistory"));
        var points = resolveSchema(schemaByName(schemas, "PointsLogEntry").at("/properties/details"));
        assertThat(windows.path("properties").isObject()).isTrue();
        assertThat(points.at("/properties/breakdown/items").isObject()).isTrue();
        assertThat(schemaByName(schemas, "NotificationCategory").path("x-enumDescriptions")
                .path("ACCOUNT_SECURITY").asText()).isNotBlank();
        assertThat(schemaByName(schemas, "SubmissionFilter").at("/properties/days/enum").toString())
                .isEqualTo("[1,3,7]");

        var token = document.path("paths").path("/api/ui/api-tokens").path("post");
        assertThat(token.at("/requestBody/content/application~1json").toString()).contains("expiresAt");
        assertThat(token.at("/responses/201/content/application~1json").toString()).contains("sbt_");
        assertThat(token.at("/responses/401/content/application~1json/examples/error/value").path("data").isNull()).isTrue();

        var paths = document.path("paths");
        assertThat(paths.path("/api/ui/notices").at("/get/parameters/0/schema/enum").toString())
                .contains("GLOBAL_TOP", "HOME_HERO");
        assertThat(paths.path("/api/admin/memberships/transactions").at("/get/parameters").toString())
                .contains("AFDIAN").doesNotContain("GLOBAL_TOP", "HOME_HERO");
        assertThat(paths.path("/api/ui/user/traffic/network").at("/get/parameters/0/schema/enum").toString())
                .isEqualTo("[7,14,30]");
        var head = paths.path("/api/ui/exports/{id}/download").at("/head/responses");
        assertThat(head.propertyNames()).containsExactlyInAnyOrder("200", "206", "401", "403", "404", "416", "500");
        assertThat(head.at("/200/content").isMissingNode()).isTrue();
    }

    private static JsonNode schemaByName(JsonNode schemas, String name) {
        return schemas.properties().stream().filter(entry -> entry.getKey().endsWith("." + name))
                .map(java.util.Map.Entry::getValue).findFirst().orElseThrow();
    }

    private static JsonNode resolveSchema(JsonNode schema) {
        var ref = schema.path("$ref").asText();
        return ref.startsWith("#/") ? document.at(ref.substring(1)) : schema;
    }

    @Test
    void sampleDownloadRangesMatchTheSampleArchive() {
        var download = document.path("paths").path("/api/ui/exports/{id}/download").path("get");
        var archive = sampleBytes(download.at("/responses/200/content/application~1x-xz"));
        var partial = sampleBytes(download.at("/responses/206/content/application~1x-xz"));
        assertThat(archive).hasSize(84);
        assertThat(partial).containsExactly(java.util.Arrays.copyOf(archive, 32));
        assertThat(download.at("/responses/206/headers/Content-Range/example").asText()).isEqualTo("bytes 0-31/84");
    }

    private static byte[] sampleBytes(JsonNode media) {
        String dataUrl = media.at("/examples/binaryBody/externalValue").asText();
        assertThat(dataUrl).startsWith("data:application/x-xz;base64,");
        return java.util.Base64.getDecoder().decode(dataUrl.substring(dataUrl.indexOf(',') + 1));
    }

    private static void requireContentExamples(JsonNode content, String label, List<String> incomplete) {
        if (content.isMissingNode()) return;
        content.properties().forEach(media -> {
            JsonNode model = media.getValue();
            String body = label + " (" + media.getKey() + ")";
            if (model.path("schema").isMissingNode()) incomplete.add(body + " has no schema");
            if (!model.has("example") && model.path("examples").isEmpty()) incomplete.add(body + " has no example");
        });
    }

    private static void assertReferencesResolve(JsonNode node) {
        if (node.isObject()) {
            String reference = node.path("$ref").asText();
            if (reference.startsWith("#/")) {
                assertThat(document.at(reference.substring(1)).isMissingNode()).as(reference).isFalse();
            }
        }
        for (JsonNode child : node) {
            assertReferencesResolve(child);
        }
    }

    private static boolean isApiPath(String path) {
        return (path.startsWith("/api/") || path.startsWith("/ping/")
                || path.startsWith("/debug/") || path.startsWith("/user/avatar/")
                || path.startsWith("/peerbanhelper/") || path.endsWith("/announce"))
                && !"/ping/queryIp/widget".equals(path);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableConfigurationProperties
    @ComponentScan(basePackageClasses = OpenApiConfiguration.class,
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(Configuration.class),
            excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = MvcDocumentation.class))
    @ImportAutoConfiguration({
            SpringDocConfiguration.class, SpringDocConfigProperties.class,
            SpringDocWebMvcConfiguration.class, SpringDocSecurityConfiguration.class
    })
    static class MvcDocumentation {
        @Bean
        static BeanFactoryPostProcessor registerControllerTypes() {
            // OpenAPI needs the actual MVC mappings and DTO types. No business request is sent to these
            // instances, so database clients, jobs and integration credentials are not needed.
            return factory -> {
                var scanner = new ClassPathScanningCandidateComponentProvider(false);
                scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
                var allocator = new SpringObjenesis();
                for (var candidate : scanner.findCandidateComponents("com.ghostchu.btn.sparkle.controller")) {
                    String name = candidate.getBeanClassName();
                    Class<?> type = ClassUtils.resolveClassName(name, factory.getBeanClassLoader());
                    factory.registerSingleton(name, allocator.newInstance(type));
                }
            };
        }
    }
}
