package com.ghostchu.btn.sparkle.openapi;

import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import com.ghostchu.btn.sparkle.controller.debug.AnalyseServiceDebugController;
import com.ghostchu.btn.sparkle.controller.debug.BanHistoryDebugController;
import com.ghostchu.btn.sparkle.controller.debug.GithubSyncDebugController;
import com.ghostchu.btn.sparkle.controller.debug.MyIPDebugController;
import com.ghostchu.btn.sparkle.controller.debug.StatisticsRefreshDebugController;
import com.ghostchu.btn.sparkle.controller.debug.SwarmTrackerDebugController;
import com.ghostchu.btn.sparkle.controller.debug.UserSwarmStatisticDebugController;
import com.ghostchu.btn.sparkle.controller.debug.UserappsHeartbeatDebugController;
import com.ghostchu.btn.sparkle.controller.ui.user.UserAvatarController;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import jakarta.servlet.http.HttpSession;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.security.web.csrf.CsrfToken;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@PropertySource("classpath:openapi.properties")
public class OpenApiConfiguration {
    static final String BEARER = "UserApiToken";
    static final String SESSION = "GitHubSession";
    static final String CSRF = "CsrfHeader";
    static final String BTN_APP_ID = "BtnAppId";
    static final String BTN_APP_SECRET = "BtnAppSecret";
    static final String BTN_INSTALLATION_ID = "BtnInstallationId";
    static final String BTN_LEGACY_BEARER = "BtnLegacyBearer";
    static final String BTN_LEGACY_AUTHENTICATION = "BtnLegacyAuthentication";
    static final String BTN_LEGACY_APP_ID = "BtnLegacyAppId";
    static final String BTN_LEGACY_APP_SECRET = "BtnLegacyAppSecret";
    static final String BTN_QUERY_APP_ID = "BtnQueryAppId";
    static final String BTN_QUERY_APP_SECRET = "BtnQueryAppSecret";
    static final String BTN_QUERY_INSTALLATION_ID = "BtnQueryInstallationId";
    static final String FLARUM = "FlarumToken";
    static final String WEBHOOK = "MembershipWebhookToken";
    static final String PATREON_SIGNATURE = "PatreonWebhookSignature";
    static final String UNSUBSCRIBE = "MailUnsubscribeToken";
    static final String ERROR_SCHEMA = "ApiError";

    static {
        // These MVC controllers return bodies directly even though they are not annotated @RestController.
        SpringDocUtils.getConfig()
                .addRequestWrapperToIgnore(CsrfToken.class, HttpSession.class)
                .addRestControllers(AnalyseServiceDebugController.class, BanHistoryDebugController.class,
                        GithubSyncDebugController.class, MyIPDebugController.class, StatisticsRefreshDebugController.class,
                        SwarmTrackerDebugController.class, UserSwarmStatisticDebugController.class,
                        UserappsHeartbeatDebugController.class, UserAvatarController.class);
    }

    @Bean
    OpenAPI sparkleOpenApi() {
        var components = new Components()
                .addSecuritySchemes(BEARER, new SecurityScheme().type(SecurityScheme.Type.HTTP)
                        .scheme("bearer").bearerFormat("Sparkle user API token")
                        .description("Send a token created in your Sparkle account settings with the Bearer authorization scheme. "
                                + "Calls run as the token owner and use the owner's current permissions."))
                .addSecuritySchemes(SESSION, apiKey(SecurityScheme.In.COOKIE, "SESSION",
                        "Browser session issued after GitHub OAuth. Unsafe requests also require CSRF protection."))
                .addSecuritySchemes(CSRF, headerKey("X-XSRF-TOKEN",
                        "Send the XSRF-TOKEN cookie value in this header together with the browser session. "
                                + "GET /api/ui/session initializes the cookie."))
                .addSecuritySchemes(BTN_APP_ID, headerKey("X-BTN-AppID", "BTN application ID."))
                .addSecuritySchemes(BTN_APP_SECRET, headerKey("X-BTN-AppSecret", "BTN application secret."))
                .addSecuritySchemes(BTN_INSTALLATION_ID, headerKey("X-BTN-InstallationID",
                        "Installation identifier for BTN auto-account authentication."))
                .addSecuritySchemes(BTN_LEGACY_BEARER, new SecurityScheme().type(SecurityScheme.Type.HTTP)
                        .scheme("bearer").bearerFormat("appId@appSecret")
                        .description("Legacy alternative to the pair of BTN application headers."))
                .addSecuritySchemes(BTN_LEGACY_AUTHENTICATION, headerKey("Authentication",
                        "Legacy BTN authentication header. Send Bearer followed by appId@appSecret."))
                .addSecuritySchemes(BTN_LEGACY_APP_ID, headerKey("BTN-AppID", "Legacy BTN application ID header."))
                .addSecuritySchemes(BTN_LEGACY_APP_SECRET, headerKey("BTN-AppSecret", "Legacy BTN application secret header."))
                .addSecuritySchemes(BTN_QUERY_APP_ID, apiKey(SecurityScheme.In.QUERY, "appId",
                        "Legacy BTN application ID query parameter."))
                .addSecuritySchemes(BTN_QUERY_APP_SECRET, apiKey(SecurityScheme.In.QUERY, "appSecret",
                        "Legacy BTN application secret query parameter."))
                .addSecuritySchemes(BTN_QUERY_INSTALLATION_ID, apiKey(SecurityScheme.In.QUERY, "installationId",
                        "Legacy BTN installation ID query parameter."))
                .addSecuritySchemes(FLARUM, headerKey("X-Sparkle-Token", "Server-side token configured for the Flarum integration."))
                .addSecuritySchemes(WEBHOOK, headerKey("X-Sparkle-Token", "Webhook token configured for the selected provider."))
                .addSecuritySchemes(PATREON_SIGNATURE, headerKey("X-Patreon-Signature",
                        "Patreon HMAC-MD5 signature for the unmodified JSON payload."))
                .addSecuritySchemes(UNSUBSCRIBE, headerKey("X-Unsubscribe-Token",
                        "Opaque token from the notification unsubscribe link."))
                .addSchemas(ERROR_SCHEMA, new ObjectSchema().description("Sparkle error envelope.")
                        .addProperty("success", new BooleanSchema()._default(false).description("Always false for an error."))
                        .addProperty("message", new StringSchema().description("Human-readable error message."))
                        .addProperty("data", new Schema<>().types(java.util.Set.of("null"))
                                .description("No payload is returned for an error."))
                        .required(List.of("success", "message", "data")));
        return new OpenAPI()
                .info(new Info().title("Sparkle BTN API").version("1")
                        .description("Sparkle account, administration, BTN client, and integration HTTP APIs. "
                                + "The contract is generated from the routes and types in this release. "
                                + "Send credentials over HTTPS. Browser pages and deployment-specific actuator endpoints "
                                + "are outside this HTTP API contract. Debug endpoints are intended for administrators."))
                .servers(List.of(new Server().url("/").description("Current Sparkle deployment")))
                .components(components);
    }

    @Bean
    ObjectMapperProvider sparkleDocumentationMappers(SpringDocConfigProperties properties) {
        var provider = new ObjectMapperProvider(properties);
        // Keep string examples such as dates and timestamps quoted for YAML consumers that infer scalar types.
        ((YAMLFactory) provider.yamlMapper().getFactory()).disable(YAMLGenerator.Feature.MINIMIZE_QUOTES);
        return provider;
    }

    @Bean
    OperationCustomizer sparkleOperationDocumentation() {
        return OpenApiOperationDetails::customize;
    }

    @Bean
    OpenApiCustomizer sparkleApiDocumentation() {
        return document -> {
            OpenApiRouteDetails.customize(document);
            OpenApiAdminDetails.customize(document);
            OpenApiWireModels.customize(document);
            OpenApiFieldDetails.customize(document);
            OpenApiExamples.customize(document);
        };
    }

    private static SecurityScheme headerKey(String name, String description) {
        return apiKey(SecurityScheme.In.HEADER, name, description);
    }

    private static SecurityScheme apiKey(SecurityScheme.In location, String name, String description) {
        return new SecurityScheme().type(SecurityScheme.Type.APIKEY).in(location).name(name).description(description);
    }
}
