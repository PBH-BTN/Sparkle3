package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.addError;
import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.header;

final class OpenApiUserDetails {
    private OpenApiUserDetails() {
    }

    static void customize(String path, HttpMethod method, Operation operation) {
        switch (path) {
            case "/api/ui/account-deletion/reauthorize" -> {
                addError(operation, "409", "The account cannot start another deletion request or a required deletion condition has not been met.");
                operation.getResponses().get("403").setDescription("System accounts cannot be deleted, or the browser CSRF token is invalid.");
                operation.getResponses().get("200").addHeaderObject("Set-Cookie",
                        header("Sparkle session cookie, when this request starts a new session.", new StringSchema()));
            }
            case "/api/ui/user/traffic" -> {
                numberBounds(operation, "page", 1, null);
                numberBounds(operation, "size", 1, 100);
                addError(operation, "400", "Page must be at least 1 and size must be between 1 and 100.");
            }
            case "/api/ui/user/traffic/network" -> {
                allowedIntegers(operation, "days", 7, 14, 30);
                parameter(operation, "days").getSchema().setDefault(30);
                addError(operation, "400", "Unsupported number of days.");
                addError(operation, "403", "This account cannot access the requested network statistics.");
            }
            case "/api/ui/home/ip-flags" -> {
                addError(operation, "400", "The inclusive UTC date range must cover at most 90 days and cannot end in the future.");
                addError(operation, "404", "The IP flag statistics feature is disabled.");
            }
            case "/api/ui/submissions" -> {
                allowedIntegers(operation, "days", 1, 3, 7);
                parameter(operation, "type").getSchema().setEnum(List.of("bans", "clients", "swarm"));
                numberBounds(operation, "page", 1, null);
                numberBounds(operation, "size", 1, 100);
                addError(operation, "400", "The submission type, date window, or pagination is invalid.");
            }
            case "/api/ui/user/profile/{uid}" ->
                    addError(operation, "404", "The requested account was not found.");
            case "/api/ui/registration" -> addError(operation, "403", "The authorized GitHub identity changed during registration.");
            case "/api/ui/exports", "/api/ui/exports/options" -> {
                addError(operation, "403", "The caller is not eligible for data exports or the browser CSRF token is invalid.");
                if (method == HttpMethod.POST) {
                    addError(operation, "503", "The export storage pool is full.");
                }
            }
            case "/api/ui/ip-query/comments", "/ping/queryIp/comments" -> {
                if (method == HttpMethod.POST) {
                    addError(operation, "404", "The parent comment is unavailable.");
                    addError(operation, "409", "IP comments are closed.");
                    addError(operation, "422", "The submitted text was rejected by the content moderation policy.");
                    addError(operation, "429", "The caller reached the hourly comment limit.");
                }
            }
            case "/api/ui/ip-query/comments/{id}", "/ping/queryIp/comments/{id}" -> {
                if (method == HttpMethod.PUT) {
                    addError(operation, "409", "The comment was modified elsewhere, or IP comments are closed.");
                    addError(operation, "422", "The submitted text was rejected by the content moderation policy.");
                } else if (method == HttpMethod.DELETE) {
                    addError(operation, "409", "The comment changed before deletion could be applied.");
                }
            }
            default -> {
                // Remaining operations use the standard request and response metadata.
            }
        }
    }

    private static void allowedIntegers(Operation operation, String name, Integer... values) {
        parameter(operation, name).getSchema().setEnum(Arrays.asList(values));
    }

    private static void numberBounds(Operation operation, String name, long minimum, Integer maximum) {
        var schema = parameter(operation, name).getSchema();
        schema.setMinimum(BigDecimal.valueOf(minimum));
        if (maximum != null) {
            schema.setMaximum(BigDecimal.valueOf(maximum));
        }
    }

    private static Parameter parameter(Operation operation, String name) {
        return operation.getParameters().stream().filter(parameter -> name.equals(parameter.getName()))
                .findFirst().orElseThrow();
    }
}
