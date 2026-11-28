package com.ghostchu.btn.sparkle.openapi;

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
        assertThat(yamlTree.path("paths").size()).isEqualTo(document.path("paths").size());
        assertThat(document.path("openapi").asText()).startsWith("3.1.");

        String exportDirectory = System.getProperty("sparkle.openapi.output");
        if (exportDirectory != null) {
            Path directory = Files.createDirectories(Path.of(exportDirectory));
            Files.write(directory.resolve("openapi.json"), json);
            Files.write(directory.resolve("openapi.yaml"), yaml);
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
        assertThat(paths.path("/ping/ruleIpDenylist").path("get").at("/responses/204/headers/X-BTN-ContentVersion").isObject())
                .isTrue();
        assertThat(paths.path("/api/ui/exports/{id}/download").path("get")
                .at("/responses/206/content/application~1x-xz/schema/format").asText()).isEqualTo("binary");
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
