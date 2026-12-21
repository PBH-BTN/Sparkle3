package com.ghostchu.btn.sparkle.openapi;

import com.ghostchu.btn.sparkle.security.AdminPolicy;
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
import io.swagger.v3.oas.models.security.SecurityRequirement;

import java.util.Locale;
import java.util.Set;

import static com.ghostchu.btn.sparkle.openapi.OpenApiConfiguration.*;

final class OpenApiHttpConventions {
    static final String JSON = "application/json";
    private static final Set<String> BROWSER_SESSION_ONLY = Set.of("/api/ui/registration", "/api/ui/logout");
    private static final Set<String> PUBLIC_UI = Set.of("/api/ui/session", "/api/ui/footer", "/api/ui/notices");

    private OpenApiHttpConventions() {
    }

    static void customize(OpenAPI document) {
        OpenApiFrameworkEndpoints.addFilterEndpoints(document);
        document.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
            operation.setOperationId(operationId(method, path));
            OpenApiSourceAnnotations.applySecurity(operation);
            OpenApiSourceAnnotations.normalizeParameterEnums(operation);
            if (isSparkleApi(path)) {
                documentSecurityFilter(path, method, operation);
            }
            if (operation.getRequestBody() != null) {
                addError(operation, "400", "The request body is missing or invalid.");
            }
            addError(operation, "500", "The server could not complete the request.");
            if (method == PathItem.HttpMethod.HEAD) {
                operation.getResponses().values().forEach(response -> response.setContent(null));
            }
        }));
    }

    private static boolean isSparkleApi(String path) {
        return (path.startsWith("/api/") && !path.startsWith("/api/integrations/"))
                || path.startsWith("/debug/") || path.startsWith("/user/avatar/") || path.endsWith("/announce");
    }

    private static void documentSecurityFilter(String path, PathItem.HttpMethod method, Operation operation) {
        boolean optional = PUBLIC_UI.contains(path);
        boolean browserOnly = BROWSER_SESSION_ONLY.contains(path);
        boolean unsafe = method != PathItem.HttpMethod.GET && method != PathItem.HttpMethod.HEAD
                && method != PathItem.HttpMethod.OPTIONS && method != PathItem.HttpMethod.TRACE;
        if (operation.getSecurity() == null) {
            if (optional) operation.addSecurityItem(new SecurityRequirement());
            if (!browserOnly) operation.addSecurityItem(new SecurityRequirement().addList(BEARER));
            var browser = new SecurityRequirement().addList(SESSION);
            if (unsafe) browser.addList(CSRF);
            operation.addSecurityItem(browser);
        }
        if (path.startsWith("/api/")) {
            addError(operation, "401", browserOnly ? "This operation requires a GitHub browser session."
                    : "The supplied API token is invalid, expired, or revoked, or authentication is required.");
        } else {
            operation.getResponses().putIfAbsent("302", new ApiResponse().description("The browser is redirected to login.")
                    .addHeaderObject("Location", header("Redirect to login.", new StringSchema().example("/login"))));
            addError(operation, "401", "The supplied API token is invalid, expired, or revoked.");
        }
        if (!browserOnly) {
            var failure = operation.getResponses().get("401");
            if (failure.getHeaders() == null || !failure.getHeaders().containsKey("WWW-Authenticate")) {
                failure.addHeaderObject("WWW-Authenticate", header("Bearer challenge when token authentication fails.",
                        new StringSchema().example("Bearer error=\"invalid_token\"")));
            }
        }
        if (path.startsWith("/api/admin/") || path.startsWith("/debug/")) {
            String policyPath = (path.equals("/api/admin/ban-ranking/rules/{id}") || path.equals("/api/admin/ip-tags/{id}/members")) ? path.replace("{id}", "1") : path;
            String access = AdminPolicy.canAccessModeratorModule(method.name(), policyPath) ? "an administrator or moderator" : "an administrator";
            String note = "Requires " + access + ".";
            String description = operation.getDescription();
            if (description == null || description.isBlank()) {
                operation.setDescription(note);
            } else if (!description.contains(note)) {
                operation.setDescription(description + " " + note);
            }
            if (!path.startsWith("/debug/")) {
                addError(operation, "403", "The caller lacks the required role or the browser CSRF token is invalid.");
            }
        } else if (unsafe) {
            addError(operation, "403", "The browser CSRF token is invalid.");
        }
    }

    private static void addError(Operation operation, String status, String description) {
        operation.getResponses().putIfAbsent(status, response(description, JSON,
                new Schema<>().$ref("#/components/schemas/" + ERROR_SCHEMA)));
    }

    static ApiResponse response(String description, String mediaType, Schema<?> schema) {
        return new ApiResponse().description(description)
                .content(new Content().addMediaType(mediaType, new MediaType().schema(schema)));
    }

    static Header header(String description, Schema<?> schema) {
        return new Header().description(description).schema(schema);
    }

    static void addParameter(Operation operation, String location, String name, String description,
                             Schema<?> schema, boolean required) {
        operation.addParametersItem(new Parameter().in(location).name(name)
                .description(description).schema(schema).required(required));
    }

    private static String operationId(PathItem.HttpMethod method, String path) {
        return method.name().toLowerCase(Locale.ROOT)
                + path.replaceAll("\\{([^}]+)}", "by-$1").replaceAll("[^A-Za-z0-9]+", "_");
    }
}
