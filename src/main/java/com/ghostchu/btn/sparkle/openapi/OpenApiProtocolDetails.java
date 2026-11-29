package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.*;

/** Contract details that are not expressed by Java return types or Spring MVC binding annotations. */
final class OpenApiProtocolDetails {
    private static final List<String> LICENSE_HASH_FIELDS = List.of("licenseTo", "description", "orderId",
            "paymentOrderId", "paymentGateway", "sku", "source", "type");
    private static final String EXPORT_PATH = "/api/ui/exports/{id}/download";
    private static final String EXAMPLE_UUID = "123e4567-e89b-42d3-a456-426614174000";
    private static final String EXAMPLE_ETAG = "\"" + EXAMPLE_UUID + "\"";

    private OpenApiProtocolDetails() {
    }

    static void customize(OpenAPI document, String path, PathItem.HttpMethod method, Operation operation) {
        if (path.startsWith("/ping/")) {
            OpenApiBtnDetails.customize(document, path, method, operation);
            return;
        }
        if (path.startsWith("/debug/")) {
            OpenApiDebugDetails.customize(path, method, operation);
            return;
        }
        switch (path) {
            case "/api/ui/session" -> operation.getResponses().get("200").addHeaderObject("Set-Cookie",
                    header("May initialize the XSRF-TOKEN cookie for subsequent browser writes.", new StringSchema()));
            case "/api/ui/registration" -> addError(operation, "409", "The current session has no pending GitHub registration.");
            case "/api/ui/api-tokens" -> {
                addError(operation, "403", "The account is suspended or the browser CSRF token is invalid.");
                if (method == PathItem.HttpMethod.POST) {
                    addError(operation, "409", "The account has reached the 25-token limit.");
                }
            }
            case "/api/ui/api-tokens/{id}" -> {
                addError(operation, "400", "The token identifier is not a UUID.");
                addError(operation, "404", "The token does not exist in the caller's account.");
            }
            case "/api/ui/mail-unsubscribe" -> {
                removeParameter(operation, "header", "X-Unsubscribe-Token");
                addError(operation, "400", "The unsubscribe link is invalid or expired, or the selected categories are invalid.");
            }
            case "/api/ui/notices", "/api/ui/ip-query/lookup", "/api/ui/ip-query/comments" ->
                    addError(operation, "400", "The filter, address, or request content is invalid.");
            case "/api/ui/ip-query/comments/{id}" -> {
                addError(operation, "404", "The comment does not exist or is unavailable to the caller.");
                addError(operation, "403", "The caller is not allowed to modify this comment.");
            }
            case "/api/ui/exports" -> {
                addError(operation, "403", "The caller is not eligible to request this export or the browser CSRF token is invalid.");
                addError(operation, "429", "The daily export limit or outstanding job limit was reached.");
            }
            case EXPORT_PATH -> exportDownload(operation, method == PathItem.HttpMethod.HEAD);
            case "/user/avatar/{uid}" -> avatar(operation);
            case "/api/integrations/flarum/user-by-github" -> OpenApiIntegrationDetails.flarum(document, operation);
            case "/api/integrations/memberships/{provider}" -> OpenApiIntegrationDetails.membershipWebhook(operation);
            case "/peerbanhelper/v1/licenses/checkRevoke" -> checkLicenseRevocation(operation);
            case "/api/admin/memberships/license-revocations" -> {
                if (method == PathItem.HttpMethod.GET) {
                    listLicenseRevocations(operation);
                } else {
                    addError(operation, "404", "The selected issued license was not found.");
                }
            }
            case "/api/admin/memberships/currency" -> operation.getResponses().addApiResponse("200",
                    response("Updated currency settings and recalculation count.", JSON, new ObjectSchema()
                            .addProperty("baseCurrency", new StringSchema().description("Selected base currency code."))
                            .addProperty("exchangeRateApiUrl", new StringSchema().format("uri-template")
                                    .description("Exchange-rate URL template. The {currency} placeholder is replaced with the source currency."))
                            .addProperty("recalculatedTransactions", new IntegerSchema().description("Number of recalculated transactions."))
                            .required(List.of("baseCurrency", "exchangeRateApiUrl", "recalculatedTransactions"))));
            case "/api/admin/memberships/sync" -> operation.getResponses().addApiResponse("200",
                    response("Membership provider synchronization result.", JSON, new ObjectSchema()
                            .addProperty("synchronizedProviders", new IntegerSchema().description("Number of providers synchronized."))
                            .required(List.of("synchronizedProviders"))));
            case "/api/admin/rules/generated-content" -> operation.getResponses().addApiResponse("200",
                    response("Generated plain-text rules.", TEXT, new StringSchema()));
            case "/announce", "/tracker/announce" -> {
                operation.setDescription("Compatibility response for BitTorrent tracker announce traffic. Authenticated requests receive "
                        + "a bencoded failure dictionary with the retry policy set to never. Unauthenticated browser requests are redirected to login.");
                operation.getResponses().remove("200");
                var rejected = response("Bencoded failure reason and retry policy. No announce is processed.", TEXT, new StringSchema());
                rejected.getContent().get(TEXT).setExample("d14:failure reason23:This is not a tracker.e15:retry in nevere");
                operation.getResponses().addApiResponse("400", rejected);
            }
            default -> {
                // The MVC signatures describe the wire format for other operations.
            }
        }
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
                "The canonical-origin session lacks the active relay state.", false, false)));
        document.path("/oauth2/relay/finish", new PathItem().get(relayOperation(
                "Finish alternate-origin OAuth",
                "Consumes the finish ticket, verifies the original browser session, and rotates its session ID before restoring the authorized identity.",
                "Redirects to the homepage or to registration when the verified GitHub user has no Sparkle account.", "/register",
                "The ticket, original browser session, or canonical-origin session is missing, expired, invalid, or mismatched.", true, true)));
        PathItem export = document.getPaths().get(EXPORT_PATH);
        if (export != null) {
            var download = export.getGet();
            export.setHead(new Operation()
                    .summary("Read data export download metadata")
                    .description("Returns the same archive headers as GET for an authorized export. HEAD sends no file bytes and does not consume a download connection.")
                    .tags(download.getTags())
                    .parameters(new ArrayList<>(download.getParameters()))
                    .responses(new ApiResponses()));
        }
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

    private static void exportDownload(Operation operation, boolean head) {
        if (!head) {
            operation.setDescription("Streams an XZ-compressed CSV to the signed-in supporter who owns the ready export. "
                    + "Supply the download token from the export notification as well as Sparkle authentication. "
                    + "Byte ranges refer to the compressed file. An If-Range mismatch returns the full file.");
        }
        operation.getParameters().stream().filter(parameter -> "token".equals(parameter.getName())).forEach(parameter -> {
            parameter.setDescription("Opaque 43-character export download token from the notification. Required in addition to Sparkle authentication.");
            parameter.setRequired(true);
            parameter.setSchema(new StringSchema().pattern("^[A-Za-z0-9_-]{43}$"));
            parameter.setExample("example-" + "0".repeat(35));
        });
        var archive = new StringSchema().format("binary").description("XZ-compressed export file.");
        Map<String, Header> downloadHeaders = Map.of(
                "Accept-Ranges", header("Supported range unit.", new StringSchema().example("bytes")),
                "ETag", header("Strong validator for this export.", new StringSchema().example(EXAMPLE_ETAG)),
                "Content-Length", header("Number of compressed bytes in the complete archive or selected range.",
                        new IntegerSchema().format("int64").example(84)),
                "Content-Encoding", header("Byte offsets are preserved without additional transfer compression.",
                        new StringSchema().example("identity")),
                "Content-Disposition", header("Attachment filename for the exported dataset.",
                        new StringSchema().example("attachment; filename=\"sparkle-bans-" + EXAMPLE_UUID + ".csv.xz\"")),
                "Cache-Control", header("The response is private and is not stored or transformed.",
                        new StringSchema().example("private, no-store, no-transform")),
                "Referrer-Policy", header("Prevents the download token from being sent as referrer data.",
                        new StringSchema().example("no-referrer")));
        var complete = head ? new ApiResponse().description("Headers for the complete export.")
                : response("Complete export archive.", "application/x-xz", archive);
        complete.setHeaders(new java.util.LinkedHashMap<>(downloadHeaders));
        var partial = head ? new ApiResponse().description("Headers for the selected range.")
                : response("Requested portion of the compressed file.", "application/x-xz", archive);
        partial.setHeaders(new java.util.LinkedHashMap<>(downloadHeaders));
        partial.addHeaderObject("Content-Length", header("Number of compressed bytes in the selected range.",
                new IntegerSchema().format("int64").example(32)));
        partial.addHeaderObject("Content-Range", header("Returned byte range and complete compressed file size.",
                new StringSchema().example("bytes 0-31/84")));
        operation.getResponses().addApiResponse("200", complete);
        operation.getResponses().addApiResponse("206", partial);
        downloadError(operation, "403", "Only active supporter accounts can download exports.", head);
        downloadError(operation, "404", "The export is missing, belongs to another account, is not ready, has expired, or the download token does not match.", head);
        operation.getResponses().addApiResponse("416", new ApiResponse().description("Only one satisfiable range of compressed bytes is accepted.")
                .addHeaderObject("Content-Range", header("Unsatisfied range and complete compressed file size.",
                        new StringSchema().example("bytes */84"))));
        if (!head) {
            downloadError(operation, "429", "This account has reached the limit of 32 concurrent downloads.", false);
            downloadError(operation, "503", "The archive or download capacity is temporarily unavailable.", false);
        } else {
            operation.getResponses().get("401").setContent(null);
            operation.getResponses().get("500").setContent(null);
        }
        addParameter(operation, "header", "Range", "Optional single byte range for a partial download.",
                new StringSchema().example("bytes=0-31"), false);
        addParameter(operation, "header", "If-Range", "Send the strong ETag received previously. A mismatch requests the whole file.",
                new StringSchema().example(EXAMPLE_ETAG), false);
    }

    private static void downloadError(Operation operation, String code, String description, boolean head) {
        operation.getResponses().addApiResponse(code, head ? new ApiResponse().description(description)
                : response(description, TEXT, new StringSchema().description("Localized download error message.")));
    }

    private static void avatar(Operation operation) {
        operation.setDescription("Returns the avatar allowed by the target account's visibility settings. "
                + "Viewing your own account redirects to its original avatar. Other accounts may receive a redirect to the original avatar "
                + "or anonymous placeholder, or a JPEG blurred by Sparkle. Conditional requests can reuse a cached blurred image.");
        Header etag = header("Strong validator for the blurred image.", new StringSchema().example("\"example-avatar-etag\""));
        Header cache = header("A cached blurred avatar requires private revalidation.", new StringSchema().example("no-cache, private"));
        operation.getResponses().addApiResponse("200", response("A blurred JPEG when the user's privacy settings allow it.",
                "image/jpeg", new StringSchema().format("binary"))
                .addHeaderObject("ETag", etag).addHeaderObject("Cache-Control", cache));
        operation.getResponses().addApiResponse("302", redirectTo("Redirects to the visible original avatar, anonymous placeholder, or login page.",
                "/img/anonymous-user.png"));
        operation.getResponses().addApiResponse("304", new ApiResponse().description("The cached blurred avatar is current. No body is returned.")
                .addHeaderObject("ETag", etag).addHeaderObject("Cache-Control", cache));
        operation.getResponses().addApiResponse("404", new ApiResponse().description("The account was not found."));
        addParameter(operation, "header", "If-None-Match", "Previously received avatar ETag.", new StringSchema(), false);
    }

    private static void checkLicenseRevocation(Operation operation) {
        operation.setDescription("Checks a PeerBanHelper license against the revocation registry using identifying field digests. "
                + "Send hashes of UTF-8 field values. Include licenseTo and the other supported fields present in the license. "
                + "For version 1 licenses, omit orderId, paymentOrderId, paymentGateway and sku, and use the digest for afdian when type is absent. "
                + "A missing licenseTo, malformed digest, or unknown fingerprint returns revoked=false.");
        removeParameter(operation, "query", "params");
        for (String name : LICENSE_HASH_FIELDS) {
            addParameter(operation, "query", name, "Lowercase SHA-256 hex digest of the license field " + name + ".",
                    new StringSchema().pattern("^[0-9a-f]{64}$"), "licenseTo".equals(name));
        }
        var result = response("The revocation lookup result.", JSON,
                new ObjectSchema().required(List.of("revoked")).addProperty("revoked",
                        new BooleanSchema().description("True when the combined field digests match a revoked license.")));
        result.getContent().get(JSON).setExample(Map.of("revoked", false));
        operation.getResponses().addApiResponse("200", result);
    }

    private static void listLicenseRevocations(Operation operation) {
        var row = new ObjectSchema()
                .addProperty("fingerprint", new StringSchema().description("Fingerprint of the revoked license."))
                .addProperty("reason", new StringSchema().description("Revocation reason."))
                .addProperty("revokedAt", new StringSchema().format("date-time").description("Time the revocation was recorded."))
                .addProperty("revokedBy", new StringSchema().description("Sparkle account ID of the administrator."));
        operation.getResponses().addApiResponse("200", response("Paginated license revocations.", JSON,
                new ObjectSchema().required(List.of("items", "total", "page", "size"))
                        .addProperty("items", new ArraySchema().items(row))
                        .addProperty("total", new IntegerSchema().format("int64").description("Total revocations."))
                        .addProperty("page", new IntegerSchema().description("Current page."))
                        .addProperty("size", new IntegerSchema().description("Effective page size, at most 100."))));
    }

    private static void removeParameter(Operation operation, String location, String name) {
        if (operation.getParameters() != null) {
            operation.getParameters().removeIf(parameter -> location.equals(parameter.getIn()) && name.equals(parameter.getName()));
        }
    }
}
