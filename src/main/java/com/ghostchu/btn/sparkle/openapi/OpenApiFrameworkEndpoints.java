package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

import java.util.List;

import static com.ghostchu.btn.sparkle.openapi.OpenApiHttpConventions.*;

/** HTTP endpoints handled by the Spring Security filter chain without an MVC handler to annotate. */
final class OpenApiFrameworkEndpoints {
    private static final String EXAMPLE_UUID = "27b931f7-6983-49d5-9468-240adef37ab7";

    private OpenApiFrameworkEndpoints() {
    }

    static void addFilterEndpoints(OpenAPI document) {
        document.path("/api/ui/logout", new PathItem().post(new Operation()
                .summary("Log out of the browser session")
                .description("Invalidates the browser session, clears its authentication, and redirects to /login. "
                        + "Send the current browser CSRF token with the session. User API tokens remain valid until they are revoked or expire.")
                .tags(List.of("Homepage and session"))
                .responses(new ApiResponses().addApiResponse("302", redirectTo("The browser session has ended.", "/login")))));
        var authorize = oauthOperation("Start GitHub authorization",
                "Starts the browser OAuth flow. The instance stores authorization state in the session. The browser follows the GitHub consent URL "
                        + "or the configured canonical-origin relay. Preserve session cookies throughout the flow.",
                redirectTo("Redirects to GitHub authorization or the canonical login origin's relay.",
                        "https://github.com/login/oauth/authorize"));
        addOAuthHeaders(authorize.getResponses().get("302"), true);
        document.path("/oauth2/authorization/github", new PathItem().get(authorize));
        var callback = oauthOperation("Complete GitHub authorization",
                "Receives the authorization code and state from GitHub in the initiating browser session. Sparkle verifies state, "
                        + "exchanges the code, and completes login, starts registration, or resumes account deletion reauthorization pending in that session.",
                redirectTo("Redirects to the homepage, registration, the alternate-origin relay, the account deletion result, or a login error screen.", "/register")
                        .addHeaderObject("Set-Cookie", header("May update the browser session after verifying the GitHub identity.", new StringSchema())));
        addParameter(callback, "query", "code", "GitHub's temporary authorization code, present on successful authorization.", new StringSchema(), false);
        addParameter(callback, "query", "state", "Opaque state returned by GitHub. Must match the state in the initiating browser session.", new StringSchema(), true);
        addParameter(callback, "query", "error", "OAuth error code when authorization is denied or otherwise fails.", new StringSchema().example("access_denied"), false);
        addParameter(callback, "query", "error_description", "Optional provider-supplied detail about an authorization error.", new StringSchema(), false);
        addParameter(callback, "query", "error_uri", "Optional provider-supplied URI describing an authorization error.", new StringSchema().format("uri-reference"), false);
        document.path("/login/oauth2/code/github", new PathItem().get(callback));
        document.path("/oauth2/relay/start", new PathItem().get(relayOperation(
                "Start alternate-origin OAuth",
                "Consumes the initiating origin's one-time ticket and prepares the canonical-origin session for GitHub login.",
                "Redirects to the canonical origin's GitHub authorization route.", "/oauth2/authorization/github",
                "The ticket is missing, expired, invalid or consumed, or the originating session is no longer available.", true, true)));
        document.path("/oauth2/relay/export", new PathItem().get(relayOperation(
                "Return authorization to the original origin",
                "Issues a new one-time ticket from the canonical-origin session after GitHub authenticates the browser.",
                "Redirects to the initiating origin's relay finish route with the new ticket.",
                "https://alternate.sparkle.example/oauth2/relay/finish?ticket=" + EXAMPLE_UUID,
                "The canonical-origin session lacks the active relay state.", false, false)
                .addSecurityItem(new io.swagger.v3.oas.models.security.SecurityRequirement().addList(OpenApiConfiguration.SESSION))));
        document.path("/oauth2/relay/finish", new PathItem().get(relayOperation(
                "Finish alternate-origin OAuth",
                "Consumes the finish ticket, verifies the original browser session, and rotates its session ID before restoring the authorized identity.",
                "Redirects to the homepage or to registration when the verified GitHub user has no Sparkle account.", "/register",
                "The ticket, original browser session, or canonical-origin session is missing, expired, invalid, or mismatched.", true, true)
                .addSecurityItem(new io.swagger.v3.oas.models.security.SecurityRequirement().addList(OpenApiConfiguration.SESSION))));
    }

    private static Operation oauthOperation(String summary, String description, ApiResponse redirectResponse) {
        return new Operation().summary(summary).description(description).tags(List.of("GitHub registration"))
                .responses(new ApiResponses().addApiResponse("302", redirectResponse));
    }

    private static Operation relayOperation(String summary, String description, String redirectDescription, String target,
                                            String badRequest, boolean hasTicket, boolean setsCookie) {
        var redirectResponse = redirectTo(redirectDescription, target);
        addOAuthHeaders(redirectResponse, setsCookie);
        var operation = oauthOperation(summary, description, redirectResponse);
        var jsonError = new ObjectSchema()
                .addProperty("timestamp", new StringSchema().format("date-time").description("Time of the HTTP error."))
                .addProperty("status", new IntegerSchema().description("HTTP status code."))
                .addProperty("error", new StringSchema().description("HTTP status phrase."))
                .addProperty("path", new StringSchema().description("Request path."));
        var failure = response(badRequest, JSON, jsonError);
        failure.getContent().addMediaType("text/html", new io.swagger.v3.oas.models.media.MediaType().schema(new StringSchema()));
        operation.getResponses().addApiResponse("400", failure);
        if (hasTicket) {
            addParameter(operation, "query", "ticket", "Opaque, single-use ticket from the previous redirect. Expires after two minutes.",
                    new StringSchema().format("uuid").example(EXAMPLE_UUID), true);
        }
        return operation;
    }

    private static ApiResponse redirectTo(String description, String example) {
        return new ApiResponse().description(description)
                .addHeaderObject("Location", header("Redirect target URI.", new StringSchema().format("uri-reference").example(example)));
    }

    private static void addOAuthHeaders(ApiResponse response, boolean setsCookie) {
        response.addHeaderObject("Referrer-Policy", header("The browser must omit its referrer on the next navigation.",
                new StringSchema().example("no-referrer")));
        if (setsCookie) {
            response.addHeaderObject("Set-Cookie", header("May create or rotate the session cookie used to continue the flow.", new StringSchema()));
        }
    }

}
