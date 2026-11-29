package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.JSON;
import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.addError;
import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.header;

final class OpenApiUserDetails {
    private OpenApiUserDetails() {
    }

    static void customize(String path, HttpMethod method, Operation operation) {
        switch (path) {
            case "/api/ui/api-tokens" -> {
                error(operation, "403", method == HttpMethod.POST
                        ? "The session account is unavailable or its CSRF token is invalid."
                        : "The session account is unavailable.");
                if (method == HttpMethod.POST) {
                    requestExample(operation, Map.of("name", "Report automation", "expiresAt", "2030-01-01T00:00:00Z"));
                    var created = tokenMetadata("2030-01-01T00:00:00Z");
                    created.put("token", "sbt_" + "EXAMPLE_".repeat(5) + "000");
                    operation.getResponses().get("201").getContent().get(JSON).setExample(created);
                    error(operation, "409", "The account has 25 token records, including expired tokens, or account deletion is in progress.");
                } else {
                    operation.getResponses().get("200").getContent().get(JSON).setExample(List.of(tokenMetadata(null)));
                }
            }
            case "/api/ui/api-tokens/{id}" -> error(operation, "403", "The session account is unavailable or its CSRF token is invalid.");
            case "/api/banhistory/query" -> {
                requestExample(operation, Map.of("peerIp", "192.0.2.0/24", "page", 1, "size", 20,
                        "sortBy", "populate_time", "sortOrder", "desc"));
                error(operation, "400", "The JSON body is invalid or the ban time range is reversed or longer than three months.");
            }
            case "/api/clientdiscovery/query" -> requestExample(operation, Map.of("peerClientName", "qBittorrent",
                    "size", 20, "sortBy", "found_at", "sortOrder", "desc"));
            case "/api/swarmtracker/query" -> requestExample(operation, Map.of("peerIp", "2001:db8::/32",
                    "fromPeerTraffic", 1048576, "page", 1, "size", 20, "sortBy", "last_time_seen", "sortOrder", "desc"));
            case "/api/ui/account-deletion/reauthorize" -> {
                error(operation, "409", "No verified GitHub binding exists, or deletion is already pending or completed.");
                error(operation, "403", "System accounts cannot be deleted, or the browser CSRF token is invalid.");
                operation.getResponses().get("200").addHeaderObject("Set-Cookie",
                        header("Sparkle session cookie, when this request starts a new session.", new StringSchema()));
            }
            case "/api/ui/afdian" -> {
                if (method == HttpMethod.DELETE) {
                    error(operation, "404", "The account has no Afdian binding.");
                }
            }
            case "/api/ui/afdian/bind" -> {
                requestExample(operation, Map.of("orderNo", "202601011234567890"));
                error(operation, "400", "The order number is invalid or the order is unpaid.");
                error(operation, "404", "No Afdian order matches the proof.");
                error(operation, "409", "This Sparkle account already has an Afdian binding or the Afdian account belongs to another user.");
                error(operation, "502", "Afdian could not provide a valid sponsor account or order response.");
                error(operation, "503", "The Afdian integration is unavailable.");
            }
            case "/api/ui/afdian/licenses", "/api/ui/memberships/licenses" -> {
                if (method == HttpMethod.POST) {
                    error(operation, "403", "The account is unavailable, or the browser CSRF token is missing or invalid.");
                    error(operation, "409", "No membership binding or unused license slot is available, or a concurrent request consumed the order.");
                    error(operation, "503", "License signing has not been configured.");
                }
            }
            case "/api/ui/memberships/{provider}", "/api/ui/memberships/{provider}/bind" -> {
                describeParameter(operation, "provider", "Case-insensitive provider key. Supported bindings are AFDIAN, PATREON, KOFI and MIANBAODUO.");
                if (method == HttpMethod.POST) {
                    requestExample(operation, Map.of("proof", "202601011234567890"));
                    error(operation, "400", "The provider, proof or payment state is invalid.");
                    error(operation, "404", "No provider transaction matches the proof.");
                    error(operation, "409", "The provider account or Sparkle account already has a conflicting binding, or a provider sync is busy.");
                    error(operation, "502", "The provider could not return a valid verification response.");
                    error(operation, "503", "This provider integration is unavailable.");
                } else {
                    error(operation, "400", "The provider is unsupported.");
                    error(operation, "404", "The account has no binding for the selected provider.");
                }
            }
            case "/api/ui/community-groups/{id}/github-status", "/api/ui/community-groups/{id}/join" -> {
                describeParameter(operation, "id", "Identifier returned by the enabled community groups list.");
                if (method == HttpMethod.POST) {
                    error(operation, "403", "The account is unavailable or the browser CSRF token is invalid.");
                }
            }
            case "/api/ui/user/traffic" -> {
                numberBounds(operation, "page", 1, null);
                numberBounds(operation, "size", 1, 100);
                addError(operation, "400", "Page must be at least 1 and size must be between 1 and 100.");
            }
            case "/api/ui/user/traffic/network" -> {
                allowedIntegers(operation, "days", 7, 14, 30);
                parameter(operation, "days").getSchema().setDefault(30);
                describeParameter(operation, "days", "Number of UTC calendar-day buckets in the requested window.");
                addError(operation, "400", "Unsupported number of days.");
                addError(operation, "403", "This account cannot access the requested network statistics.");
            }
            case "/api/ui/home/ip-flags" -> {
                describeParameter(operation, "from", "First day in the inclusive UTC range, formatted as YYYY-MM-DD.");
                describeParameter(operation, "to", "Last day in the inclusive UTC range, formatted as YYYY-MM-DD.");
                addError(operation, "400", "The inclusive UTC date range must cover at most 90 days and cannot end in the future.");
                addError(operation, "404", "The IP flag statistics feature is disabled.");
            }
            case "/api/ui/statistics/home" -> {
                allowedIntegers(operation, "days", 1, 7, 14, 30);
                describeParameter(operation, "days", "Length of the statistics window in days.");
                describeParameter(operation, "source", "Data source. Use ban for ban observations or all for all peer observations.");
                error(operation, "400", "The window or data source is unsupported.");
            }
            case "/api/ui/peer-insights/ban", "/api/ui/peer-insights/swarm" -> {
                allowedIntegers(operation, "days", 1, 3, 7);
                describeParameter(operation, "days", "Maximum age of observations, in days.");
                error(operation, "400", "The selected reporting window is unsupported.");
            }
            case "/api/ui/messages", "/api/ui/messages/{id}/conversation", "/api/ui/points/logs" -> {
                describePaging(operation, 100);
                if (path.equals("/api/ui/messages")) {
                    describeParameter(operation, "unreadOnly", "When true, omit inbox entries that are already marked as read.");
                }
            }
            case "/api/ui/messages/{id}", "/api/ui/messages/{id}/read" ->
                    describeParameter(operation, "id", "Inbox entry identifier returned by the message list.");
            case "/api/ui/notices" -> {
                describeParameter(operation, "placement", "Use GLOBAL_TOP for the site-wide banner or HOME_HERO for the home page banner. Missing or blank input defaults to GLOBAL_TOP.");
                parameter(operation, "placement").getSchema().setEnum(List.of("GLOBAL_TOP", "HOME_HERO"));
                parameter(operation, "placement").getSchema().setDefault("GLOBAL_TOP");
                error(operation, "400", "The specified placement is unsupported.");
            }
            case "/api/ui/submissions" -> {
                allowedIntegers(operation, "days", 1, 3, 7);
                parameter(operation, "type").getSchema().setEnum(List.of("bans", "clients", "swarm"));
                describeParameter(operation, "type", "Choose the owned-application ban, client-discovery or swarm dataset.");
                describeParameter(operation, "days", "Number of days of recent submissions to include.");
                numberBounds(operation, "page", 1, null);
                numberBounds(operation, "size", 1, 100);
                addError(operation, "400", "The submission type, date window, or pagination is invalid.");
            }
            case "/api/ui/user/profile/{uid}" ->
                    addError(operation, "404", "The requested account was not found.");
            case "/api/ui/user/profile/{uid}/email" -> {
                requestExample(operation, Map.of("subject", "Question about BTN", "content", "Can you help with my application settings?"));
                error(operation, "400", "The plain-text subject or message is blank or exceeds 80 or 2000 characters respectively.");
                error(operation, "403", "Recipient or instance policy prohibits the contact email, or the browser CSRF token is invalid.");
                error(operation, "429", "The sender reached the daily limit of 15 contact emails.");
            }
            case "/api/ui/user/profile/{uid}/message" -> {
                requestExample(operation, Map.of("subject", "Question about BTN", "content", "Can you help with my application settings?"));
                error(operation, "400", "The subject or message is blank or exceeds 500 or 20000 characters respectively.");
                error(operation, "403", "Recipient policy prohibits the direct message, or the browser CSRF token is invalid.");
                error(operation, "429", "The sender reached the daily limit of 15 direct messages.");
            }
            case "/api/ui/registration" -> {
                error(operation, "403", method == HttpMethod.POST
                        ? "The authorized GitHub identity changed during registration or the browser CSRF token is invalid."
                        : "The authorized GitHub identity changed during registration.");
            }
            case "/api/ui/exports", "/api/ui/exports/options" -> {
                addError(operation, "403", "The caller is not eligible for data exports or the browser CSRF token is invalid.");
                if (method == HttpMethod.POST) {
                    addError(operation, "503", "The export storage pool is full.");
                    exportExamples(operation);
                } else {
                    describeParameter(operation, "language", "Language of the export limits. Values starting with en select English. Other values select Chinese.");
                }
            }
            case "/api/ui/mail-unsubscribe" -> {
                if (method == HttpMethod.POST) {
                    requestExample(operation, Map.of("categories", List.of("CHANGELOG", "DAILY_ANNOUNCEMENT")));
                }
            }
            case "/api/ui/notifications/preferences" -> {
                if (method == HttpMethod.PUT) {
                    requestExample(operation, Map.of("preferences", List.of(
                            Map.of("category", "DIRECT_MESSAGE", "inboxEnabled", true, "emailEnabled", false))));
                }
            }
            case "/api/ui/user/privacy" -> {
                if (method == HttpMethod.PUT) {
                    requestExample(operation, Map.of("avatarVisibility", "BLURRED", "usernameVisibility", "FULL",
                            "pointsVisibility", "HIDDEN", "lifetimeTrafficVisibility", "SHOW"));
                }
            }
            case "/api/ui/exports/{id}/download" -> {
                describeParameter(operation, "id", "Export UUID from the queued response or completion notification.");
                describeParameter(operation, "token", "Download token supplied in the export completion notification.");
            }
            case "/api/ui/ip-query/lookup" -> describeParameter(operation, "query", "Literal IPv4 or IPv6 address or CIDR range.");
            case "/api/ui/ip-query/comments" -> {
                if (method == HttpMethod.POST) {
                    requestExample(operation, Map.of("scope", "192.0.2.11", "content", "Observed in a recent swarm."));
                    addError(operation, "404", "The parent comment is unavailable.");
                    addError(operation, "409", "IP comments are closed.");
                    addError(operation, "422", "The submitted text was rejected by the content moderation policy.");
                    addError(operation, "429", "The caller reached the hourly comment limit.");
                } else {
                    describePaging(operation, 50);
                }
            }
            case "/api/ui/ip-query/comments/{id}" -> {
                describeParameter(operation, "id", "Numeric comment identifier returned by the comment list or create response.");
                if (method == HttpMethod.PUT) {
                    requestExample(operation, Map.of("revision", 1, "content", "Updated observation from the same swarm."));
                    addError(operation, "409", "The comment was modified elsewhere, or IP comments are closed.");
                    addError(operation, "422", "The submitted text was rejected by the content moderation policy.");
                } else if (method == HttpMethod.DELETE) {
                    addError(operation, "409", "The comment changed before deletion could be applied.");
                }
            }
            case "/api/ui/userapps" -> {
                if (method == HttpMethod.POST) {
                    requestExample(operation, Map.of("comment", "Home BTN client"));
                    error(operation, "400", "The application name is missing or exceeds 100 characters after trimming.");
                    error(operation, "403", "The browser CSRF token is missing or invalid.");
                }
            }
            case "/api/ui/userapps/{appId}/resetAppSecret" -> operation.setDeprecated(true);
            default -> {
                // Remaining operations use the standard request and response metadata.
            }
        }
    }

    private static void error(Operation operation, String status, String description) {
        addError(operation, status, description);
        operation.getResponses().get(status).setDescription(description);
    }

    private static void requestExample(Operation operation, Map<String, Object> example) {
        operation.getRequestBody().getContent().values().forEach(mediaType -> mediaType.setExample(example));
    }

    private static Map<String, Object> tokenMetadata(String expiresAt) {
        var metadata = new LinkedHashMap<String, Object>();
        metadata.put("id", "27b931f7-6983-49d5-9468-240adef37ab7");
        metadata.put("name", "Report automation");
        metadata.put("prefix", "sbt_EXAMPLE_");
        metadata.put("createdAt", "2026-11-01T12:00:00Z");
        metadata.put("expiresAt", expiresAt);
        return metadata;
    }

    private static void exportExamples(Operation operation) {
        var media = operation.getRequestBody().getContent().get(JSON);
        media.addExamples("bans", new Example().summary("Ban history within a network")
                .value(Map.of("category", "BANS", "filters", Map.of("peerIp", "192.0.2.0/24"), "language", "en")));
        media.addExamples("clients", new Example().summary("Client discovery by client name")
                .value(Map.of("category", "CLIENTS", "filters", Map.of("peerClientName", "qBittorrent"))));
        media.addExamples("swarm", new Example().summary("Swarm observations for a peer address")
                .value(Map.of("category", "SWARM", "filters", Map.of("peerIp", "2001:db8::10"))));
        media.addExamples("traffic", new Example().summary("Daily traffic with no filters")
                .value(Map.of("category", "TRAFFIC")));
        media.addExamples("submissions", new Example().summary("Owned applications' swarm submissions over seven days")
                .value(Map.of("category", "SUBMISSIONS", "filters", Map.of("type", "swarm", "days", 7))));
    }

    private static void describePaging(Operation operation, int maximumSize) {
        describeParameter(operation, "page", "One-based page number. Values below one are treated as one.");
        describeParameter(operation, "size", "Requested page size. The server restricts the effective size to 1–" + maximumSize + ".");
    }

    private static void describeParameter(Operation operation, String name, String description) {
        parameter(operation, name).setDescription(description);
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
