package com.ghostchu.btn.sparkle.openapi;

import com.ghostchu.btn.sparkle.security.AdminPolicy;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.ghostchu.btn.sparkle.openapi.OpenApiConfiguration.*;

final class OpenApiRouteDetails {
    static final String JSON = "application/json";
    static final String TEXT = "text/plain";

    private static final Set<String> OPTIONAL_SESSION = Set.of("/api/ui/session", "/api/ui/footer", "/api/ui/notices");
    private static final Set<String> SESSION_ONLY = Set.of("/api/ui/registration", "/api/ui/logout");
    private static final String UNSUBSCRIBE_PATH = "/api/ui/mail-unsubscribe";

    private OpenApiRouteDetails() {
    }

    static void customize(OpenAPI document) {
        OpenApiProtocolDetails.addFilterEndpoints(document);
        document.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
            if (operation.getParameters() != null) {
                // Swagger may reuse the same scalar schema across unrelated parameters.
                operation.setParameters(operation.getParameters().stream()
                        .map(parameter -> Json31.mapper().convertValue(parameter, Parameter.class))
                        .collect(java.util.stream.Collectors.toCollection(ArrayList::new)));
            }
            operation.setOperationId(operationId(method, path));
            operation.setSecurity(new ArrayList<>());
            if (path.startsWith("/api/integrations/flarum/")) {
                operation.addSecurityItem(require(FLARUM));
                addError(operation, "401", "The Flarum integration credential is invalid.");
            } else if (path.startsWith("/api/integrations/memberships/")) {
                operation.addSecurityItem(require(WEBHOOK));
                operation.addSecurityItem(require(PATREON_SIGNATURE));
                operation.addSecurityItem(new SecurityRequirement());
            } else if (path.startsWith("/ping/")) {
                documentBtnAuthentication(path, operation);
            } else if (UNSUBSCRIBE_PATH.equals(path)) {
                if (isUnsafe(method)) {
                    operation.addSecurityItem(require(UNSUBSCRIBE).addList(CSRF));
                    operation.addSecurityItem(require(UNSUBSCRIBE).addList(BEARER));
                    addError(operation, "403", "CSRF token is missing or invalid.");
                } else {
                    operation.addSecurityItem(require(UNSUBSCRIBE));
                }
                addError(operation, "401", "A supplied API token is invalid, expired, or revoked.");
            } else if (path.startsWith("/api/") || path.startsWith("/debug/")
                    || path.startsWith("/user/avatar/") || path.endsWith("/announce")) {
                documentSessionAuthentication(path, method, operation);
            } else if (path.equals("/oauth2/relay/export") || path.equals("/oauth2/relay/finish")) {
                operation.addSecurityItem(require(SESSION));
            }
            if (operation.getRequestBody() != null) {
                addError(operation, "400", "The request body is missing or invalid.");
            }
            addError(operation, "500", "The server could not complete the request.");
            if (path.startsWith("/debug/")) {
                operation.getResponses().addApiResponse("200", response("Result of the diagnostic operation.", TEXT, new StringSchema()));
            }
            OpenApiProtocolDetails.customize(document, path, method, operation);
            OpenApiUserDetails.customize(path, method, operation);
        }));
    }

    private static void documentSessionAuthentication(String path, PathItem.HttpMethod method, Operation operation) {
        boolean optional = OPTIONAL_SESSION.contains(path);
        boolean sessionOnly = SESSION_ONLY.contains(path);
        if (optional) {
            operation.addSecurityItem(new SecurityRequirement());
        }
        if (!sessionOnly) {
            operation.addSecurityItem(require(BEARER));
        }
        SecurityRequirement browser = require(SESSION);
        if (isUnsafe(method)) {
            browser.addList(CSRF);
        }
        operation.addSecurityItem(browser);

        if (path.startsWith("/api/")) {
            String description = sessionOnly
                    ? "This operation requires a GitHub browser session."
                    : "A supplied API token is invalid, expired, revoked, or owned by a suspended account.";
            if (!optional && !sessionOnly) {
                description = "Authentication is required. " + description;
            }
            addError(operation, "401", description);
        } else {
            operation.getResponses().putIfAbsent("302", redirect("Redirects an anonymous browser to the login page."));
            if (!sessionOnly) {
                addError(operation, "401", "The supplied API token is invalid, expired, or revoked.");
            }
        }
        if (!sessionOnly) {
            operation.getResponses().get("401").addHeaderObject("WWW-Authenticate",
                    header("Bearer challenge returned when API token authentication fails.", new StringSchema()));
        }
        if (path.startsWith("/api/admin/") || path.startsWith("/debug/")) {
            String role = AdminPolicy.canAccessModeratorModule(path) ? "an administrator or moderator" : "an administrator";
            operation.setDescription(operation.getDescription() + " Requires " + role + ".");
            if (path.startsWith("/debug/")) {
                operation.getResponses().addApiResponse("302", redirect("The caller is anonymous or lacks the administrator role."));
            } else {
                addError(operation, "403", "The caller lacks the required role or the browser CSRF token is invalid.");
            }
        } else if (isUnsafe(method)) {
            addError(operation, "403", "The caller is not allowed to perform this operation or the browser CSRF token is invalid.");
        }
    }

    private static void documentBtnAuthentication(String path, Operation operation) {
        if ("/ping/captcha/createSession".equals(path)) {
            return;
        }
        boolean rule = path.startsWith("/ping/rule");
        boolean widget = "/ping/queryIp/widget/data".equals(path);
        if (rule) {
            operation.addSecurityItem(new SecurityRequirement());
        }
        operation.addSecurityItem(require(BTN_APP_ID).addList(BTN_APP_SECRET));
        operation.addSecurityItem(require(BTN_INSTALLATION_ID));
        operation.addSecurityItem(require(BTN_LEGACY_BEARER));
        operation.addSecurityItem(require(BTN_LEGACY_AUTHENTICATION));
        operation.addSecurityItem(require(BTN_LEGACY_APP_ID).addList(BTN_LEGACY_APP_SECRET));
        operation.addSecurityItem(require(BTN_QUERY_APP_ID).addList(BTN_QUERY_APP_SECRET));
        operation.addSecurityItem(require(BTN_QUERY_INSTALLATION_ID));
        operation.setDescription(operation.getDescription()
                + " BTN clients should send the application headers. Legacy clients also support the appId and "
                + "appSecret pair or the installationId query parameter.");
        if (!widget && !"/ping/config".equals(path)) {
            addParameter(operation, "header", "X-BTN-PowID", "Challenge ID. Required when this BTN capability enables proof of work.",
                    new StringSchema(), false);
            addParameter(operation, "header", "X-BTN-PowSolution", "Solved challenge. Required together with X-BTN-PowID.",
                    new StringSchema(), false);
            addError(operation, "403", "Application access was denied or the required proof-of-work challenge was invalid.");
        }
        if (path.startsWith("/ping/queryIp/") && !widget) {
            addError(operation, "404", "The BTN application or requested resource was not found.");
        }
    }

    static boolean isUnsafe(PathItem.HttpMethod method) {
        return method != PathItem.HttpMethod.GET && method != PathItem.HttpMethod.HEAD
                && method != PathItem.HttpMethod.OPTIONS && method != PathItem.HttpMethod.TRACE;
    }

    static void addError(Operation operation, String status, String description) {
        if (operation.getResponses() == null) {
            operation.setResponses(new ApiResponses());
        }
        var response = operation.getResponses().computeIfAbsent(status, ignored -> new ApiResponse());
        String previous = response.getDescription();
        if (previous == null || previous.equals("default response") || description.contains(previous)) {
            response.setDescription(description);
        } else if (!previous.contains(description)) {
            response.setDescription(previous.endsWith(".") ? previous + " " + description : previous + ". " + description);
        }
        // Springdoc may infer the handler's success DTO when an annotated error has no content.
        // Error statuses added here use Sparkle's actual exception envelope.
        response.setContent(content(JSON, new Schema<>().$ref("#/components/schemas/" + ERROR_SCHEMA)));
    }

    static ApiResponse response(String description, String mediaType, Schema<?> schema) {
        return new ApiResponse().description(description).content(content(mediaType, schema));
    }

    static Content content(String mediaType, Schema<?> schema) {
        return new Content().addMediaType(mediaType, new MediaType().schema(schema));
    }

    static Header header(String description, Schema<?> schema) {
        return new Header().description(description).schema(schema);
    }

    static ApiResponse redirect(String description) {
        return new ApiResponse().description(description)
                .addHeaderObject("Location", header("Redirect target URI.", new StringSchema().format("uri-reference")));
    }

    static SecurityRequirement require(String scheme) {
        return new SecurityRequirement().addList(scheme);
    }

    static void addParameter(Operation operation, String location, String name, String description, Schema<?> schema, boolean required) {
        if (operation.getParameters() != null && operation.getParameters().stream()
                .anyMatch(p -> name.equalsIgnoreCase(p.getName()) && location.equals(p.getIn()))) {
            return;
        }
        operation.addParametersItem(new io.swagger.v3.oas.models.parameters.Parameter()
                .in(location).name(name).description(description).schema(schema).required(required));
    }

    private static String operationId(PathItem.HttpMethod method, String path) {
        return method.name().toLowerCase(Locale.ROOT)
                + path.replaceAll("\\{([^}]+)}", "by-$1")
                .replaceAll("[^A-Za-z0-9]+", "_");
    }
}
