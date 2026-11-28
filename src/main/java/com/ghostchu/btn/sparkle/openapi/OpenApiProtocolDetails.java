package com.ghostchu.btn.sparkle.openapi;

import com.ghostchu.btn.sparkle.controller.ping.dto.BtnConfig;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnRuleset;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

import java.util.List;

import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.*;

/** Contract details that are not expressed by Java return types or Spring MVC binding annotations. */
final class OpenApiProtocolDetails {
    private static final List<String> LICENSE_HASH_FIELDS = List.of("licenseTo", "description", "orderId",
            "paymentOrderId", "paymentGateway", "sku", "source", "type");

    private OpenApiProtocolDetails() {
    }

    static void customize(OpenAPI document, String path, PathItem.HttpMethod method, Operation operation) {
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
            case "/api/ui/notices", "/api/ui/ip-query/lookup", "/api/ui/ip-query/comments",
                    "/ping/queryIp", "/ping/queryIp/widget/data", "/ping/queryIp/lookup", "/ping/queryIp/comments" ->
                    addError(operation, "400", "The filter, address, or request content is invalid.");
            case "/api/ui/ip-query/comments/{id}", "/ping/queryIp/comments/{id}" -> {
                addError(operation, "404", "The comment does not exist or is unavailable to the caller.");
                addError(operation, "403", "The caller is not allowed to modify this comment.");
            }
            case "/ping/queryIp/commentCounts" -> {
                var addresses = new ArraySchema().items(new StringSchema().description("Individual IPv4 or IPv6 address."));
                addresses.setMinItems(1);
                addresses.setMaxItems(50);
                addresses.setDescription("Individual addresses to count, with 1 to 50 entries.");
                operation.setRequestBody(new RequestBody().required(true).content(content(JSON, addresses)));
                var counts = new ObjectSchema().additionalProperties(new IntegerSchema().format("int64"));
                operation.getResponses().addApiResponse("200",
                        response("Counts of approved comments keyed by input IP address.", JSON, counts));
                addError(operation, "429", "The application exceeded the configured comment-count request limit.");
            }
            case "/ping/config" -> {
                var config = model(document, BtnConfig.class);
                Schema<?> schema = document.getComponents().getSchemas().get(componentName(config));
                schema.getProperties().get("min_protocol_version").setDescription("Lowest supported BTN protocol version.");
                schema.getProperties().get("max_protocol_version").setDescription("Highest supported BTN protocol version.");
                schema.getProperties().get("proof_of_work_captcha").setDescription("Proof-of-work challenge URL.");
                schema.addProperty("ability", btnCapabilities());
                operation.getResponses().addApiResponse("200", response("BTN configuration for this application.", JSON, config));
            }
            case "/ping/ruleIpDenylist", "/ping/ruleIpAllowlist" -> {
                operation.getResponses().addApiResponse("200", response("Current IP rules.", TEXT, new StringSchema())
                        .addHeaderObject("X-BTN-ContentVersion", contentVersion()));
                operation.getResponses().addApiResponse("204", new ApiResponse().description("The caller's rule revision is current.")
                        .addHeaderObject("X-BTN-ContentVersion", contentVersion()));
            }
            case "/ping/rulePeerIdentity" -> operation.getResponses().addApiResponse("200",
                    response("Rules grouped by type and category.", JSON, model(document, BtnRuleset.class))
                            .addHeaderObject("X-BTN-ContentVersion", contentVersion()));
            case "/ping/syncBanHistory", "/ping/syncSwarm" -> operation.getResponses().addApiResponse("200",
                    new ApiResponse().description("The submission was accepted."));
            case "/api/ui/exports" -> {
                addError(operation, "403", "The caller is not eligible to request this export or the browser CSRF token is invalid.");
                addError(operation, "429", "The daily export limit or outstanding job limit was reached.");
            }
            case "/api/ui/exports/{id}/download" -> exportDownload(operation);
            case "/user/avatar/{uid}" -> avatar(operation);
            case "/api/integrations/flarum/user-by-github" -> {
                removeParameter(operation, "header", "X-Sparkle-Token");
                addError(operation, "400", "The GitHub account ID is invalid.");
                addError(operation, "503", "The Flarum credential has not been configured.");
            }
            case "/api/integrations/memberships/{provider}" -> membershipWebhook(operation);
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
                            .addProperty("exchangeRateApiUrl", new StringSchema().format("uri").description("Exchange rate service URL."))
                            .addProperty("recalculatedTransactions", new IntegerSchema().description("Number of recalculated transactions."))
                            .required(List.of("baseCurrency", "exchangeRateApiUrl", "recalculatedTransactions"))));
            case "/api/admin/memberships/sync" -> operation.getResponses().addApiResponse("200",
                    response("Membership provider synchronization result.", JSON, new ObjectSchema()
                            .addProperty("synchronizedProviders", new IntegerSchema().description("Number of providers synchronized."))
                            .required(List.of("synchronizedProviders"))));
            case "/api/admin/rules/generated-content" -> operation.getResponses().addApiResponse("200",
                    response("Generated plain-text rules.", TEXT, new StringSchema()));
            case "/announce", "/tracker/announce" -> {
                operation.getResponses().remove("200");
                operation.getResponses().addApiResponse("400", response("Bencoded unsupported-tracker response.", TEXT, new StringSchema()));
            }
            default -> {
                // The MVC signatures describe the wire format for other operations.
            }
        }
    }

    static void addFilterEndpoints(OpenAPI document) {
        document.path("/api/ui/logout", new PathItem().post(new Operation()
                .summary("Log out of the browser session").description("Invalidates the browser session and redirects to /login.")
                .tags(List.of("Homepage and session"))
                .responses(new ApiResponses().addApiResponse("302", redirect("The browser session has ended.")))));
        document.path("/oauth2/authorization/github", new PathItem().get(oauthOperation(
                "Start GitHub authorization", "Navigates the browser to GitHub consent, possibly via the instance's canonical login origin.")));
        var callback = oauthOperation("Complete GitHub authorization",
                "GitHub returns the browser to this URL with the authorization code and the original state.");
        addParameter(callback, "query", "code", "GitHub authorization code for a successful authorization.", new StringSchema(), false);
        addParameter(callback, "query", "state", "Original, opaque OAuth state.", new StringSchema(), true);
        addParameter(callback, "query", "error", "OAuth error returned by the provider when authorization fails.", new StringSchema(), false);
        document.path("/login/oauth2/code/github", new PathItem().get(callback));
        document.path("/oauth2/relay/start", new PathItem().get(relayOperation("Start alternate-origin OAuth",
                "Starts canonical-origin GitHub authorization after consuming the browser's one-time relay ticket.", true)));
        document.path("/oauth2/relay/export", new PathItem().get(relayOperation("Return authorization to the original origin",
                "Issues a one-time ticket after GitHub authorization and redirects the same browser back to its original origin.", false)));
        document.path("/oauth2/relay/finish", new PathItem().get(relayOperation("Finish alternate-origin OAuth",
                "Consumes the relay ticket and restores the authorized identity to the original browser session.", true)));
    }

    private static Operation oauthOperation(String summary, String description) {
        return new Operation().summary(summary).description(description).tags(List.of("GitHub registration"))
                .responses(new ApiResponses().addApiResponse("302", redirect("Continues the browser OAuth flow.")));
    }

    private static Operation relayOperation(String summary, String description, boolean hasTicket) {
        var operation = oauthOperation(summary, description);
        operation.getResponses().addApiResponse("400", new ApiResponse().description("The required relay state is missing, expired, or invalid."));
        if (hasTicket) {
            addParameter(operation, "query", "ticket", "Opaque one-time ticket issued by Sparkle.", new StringSchema(), true);
        }
        return operation;
    }

    private static void exportDownload(Operation operation) {
        var archive = new StringSchema().format("binary").description("XZ-compressed export file.");
        operation.getResponses().addApiResponse("200", response("Complete export.", "application/x-xz", archive)
                .addHeaderObject("Accept-Ranges", header("Supported range unit.", new StringSchema().example("bytes")))
                .addHeaderObject("ETag", header("Validator for this export.", new StringSchema()))
                .addHeaderObject("Content-Disposition", header("Suggested attachment file name.", new StringSchema())));
        operation.getResponses().addApiResponse("206", response("Requested byte range.", "application/x-xz", archive)
                .addHeaderObject("Content-Range", header("Returned byte range and full file size.", new StringSchema())));
        operation.getResponses().addApiResponse("403", response("The caller is not eligible to download exports.", TEXT, new StringSchema()));
        operation.getResponses().addApiResponse("404", response("The export or download link is invalid, expired, or unavailable.", TEXT, new StringSchema()));
        operation.getResponses().addApiResponse("416", new ApiResponse().description("Requested byte range is invalid or unsupported.")
                .addHeaderObject("Content-Range", header("Unsatisfied byte range and full file size.", new StringSchema())));
        operation.getResponses().addApiResponse("429", response("The account has reached the concurrent download limit.", TEXT, new StringSchema()));
        operation.getResponses().addApiResponse("503", new ApiResponse().description("The archive cannot currently be read."));
        addParameter(operation, "header", "Range", "Optional single byte range for a partial download.",
                new StringSchema().example("bytes=0-1023"), false);
        addParameter(operation, "header", "If-Range", "ETag to validate a partial download.",
                new StringSchema(), false);
    }

    private static void avatar(Operation operation) {
        operation.getResponses().addApiResponse("200", response("A blurred JPEG when the user's privacy settings allow it.",
                "image/jpeg", new StringSchema().format("binary"))
                .addHeaderObject("ETag", header("Validator for the cached avatar.", new StringSchema())));
        operation.getResponses().addApiResponse("302", redirect("Redirects to the visible avatar, anonymous placeholder, or login page."));
        operation.getResponses().addApiResponse("304", new ApiResponse().description("Cached blurred avatar is current."));
        operation.getResponses().addApiResponse("404", new ApiResponse().description("The account was not found."));
        addParameter(operation, "header", "If-None-Match", "Previously received avatar ETag.", new StringSchema(), false);
    }

    private static void membershipWebhook(Operation operation) {
        operation.setDescription("Receives provider-native webhook events. Patreon signs the unmodified JSON payload "
                + "in X-Patreon-Signature. Ko-fi sends a verification_token in the JSON payload, normally encoded "
                + "as the data form field. Ko-fi also accepts X-Sparkle-Token when the payload has no token. "
                + "The signed or verified payload is limited to 1,048,576 characters.");
        removeParameter(operation, "header", "X-Sparkle-Token");
        removeParameter(operation, "header", "X-Patreon-Signature");
        removeParameter(operation, "query", "data");

        var patreon = new ObjectSchema().description("Patreon member webhook in JSON:API format.")
                .addProperty("data", new ObjectSchema()
                        .addProperty("id", new StringSchema().description("Patreon member ID."))
                        .addProperty("type", new StringSchema().description("Resource type. Member events use member."))
                        .addProperty("attributes", new ObjectSchema().description("Provider-defined member attributes."))
                        .addProperty("relationships", new ObjectSchema().description("Provider-defined member relationships.")))
                .addProperty("included", new ArraySchema().items(new ObjectSchema())
                        .description("Optional related Patreon resources."));
        var kofi = new ObjectSchema().description("Ko-fi event object.")
                .addProperty("verification_token", new StringSchema().description("Ko-fi verification token."))
                .addProperty("type", new StringSchema().description("Ko-fi transaction type."))
                .addProperty("message_id", new StringSchema().description("Unique event ID."))
                .addProperty("kofi_transaction_id", new StringSchema().description("Unique transaction ID."))
                .addProperty("timestamp", new StringSchema().format("date-time").description("Event timestamp."))
                .addProperty("amount", new StringSchema().description("Transaction amount as a decimal string."))
                .addProperty("currency", new StringSchema().description("Currency code."))
                .addProperty("from_name", new StringSchema().description("Name entered by the sender."))
                .addProperty("email", new StringSchema().format("email").description("Sender email, when supplied."));
        var payloads = new io.swagger.v3.oas.models.media.ComposedSchema().anyOf(List.of(patreon, kofi));
        var form = new ObjectSchema().required(List.of("data"))
                .addProperty("data", new StringSchema()
                        .description("JSON-encoded Ko-fi event, including verification_token unless the token is supplied as a header."));
        operation.setRequestBody(new RequestBody().required(true).description("The provider webhook payload.")
                .content(content(JSON, payloads).addMediaType("application/x-www-form-urlencoded",
                        new io.swagger.v3.oas.models.media.MediaType().schema(form))));
        operation.getResponses().addApiResponse("200", response("Webhook received. Non-member or unsupported event types may produce zero records.",
                JSON, new ObjectSchema().required(List.of("accepted", "records"))
                        .addProperty("accepted", new BooleanSchema().description("True when the webhook was received."))
                        .addProperty("records", new IntegerSchema().description("Number of ledger records ingested."))));
        addError(operation, "401", "The provider signature or verification token is invalid.");
        addError(operation, "503", "The selected provider's integration is not configured.");
        var provider = operation.getParameters().stream().filter(parameter -> "provider".equals(parameter.getName())).findFirst();
        provider.ifPresent(parameter -> parameter.setDescription("Webhook provider key. Supported providers are patreon and kofi."));
    }

    private static void checkLicenseRevocation(Operation operation) {
        removeParameter(operation, "query", "params");
        for (String name : LICENSE_HASH_FIELDS) {
            addParameter(operation, "query", name, "Lowercase SHA-256 hex digest of the license field " + name + ".",
                    new StringSchema().pattern("[0-9a-f]{64}"), "licenseTo".equals(name));
        }
        operation.getResponses().addApiResponse("200", response("The revocation lookup result.", JSON,
                new ObjectSchema().required(List.of("revoked")).addProperty("revoked",
                        new BooleanSchema().description("True if a matching revoked license is recorded. Invalid hashes return false."))));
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

    private static Schema<?> btnCapabilities() {
        var capabilities = new ObjectSchema().description("Configured BTN capabilities keyed by their protocol names.");
        for (String name : List.of("submit_bans", "submit_swarm", "heartbeat", "ip_denylist", "ip_allowlist",
                "rule_peer_identity", "ip_query", "reconfigure")) {
            var capability = new ObjectSchema()
                    .addProperty("config_key", new StringSchema().description("Protocol capability key.").example(name));
            if ("reconfigure".equals(name)) {
                capability.addProperty("version", new StringSchema().description("Current configuration revision."));
            } else {
                capability.addProperty("endpoint", endpoint("Capability endpoint."))
                        .addProperty("pow_captcha", new BooleanSchema().description("Whether this operation requires proof of work."));
            }
            if ("ip_query".equals(name)) {
                capability.addProperty("lookup_endpoint", endpoint("Address and CIDR lookup."))
                        .addProperty("comments_endpoint", endpoint("Read or create comments on an address or CIDR."))
                        .addProperty("comment_counts_endpoint", endpoint("Batch counts of approved comments."))
                        .addProperty("iframe_endpoint", endpoint("Browser widget URL."))
                        .addProperty("comment_counts_pow_captcha", new BooleanSchema().description("Whether comment counts need proof of work."));
            } else {
                capability.addProperty("interval", new IntegerSchema().format("int64").description("Recommended request interval in milliseconds."))
                        .addProperty("random_initial_delay", new IntegerSchema().format("int64")
                                .description("Maximum initial jitter in milliseconds."));
            }
            if ("heartbeat".equals(name)) {
                capability.addProperty("multi_if", new BooleanSchema().description("Whether the heartbeat supports multiple interfaces."));
            }
            capabilities.addProperty(name, capability);
        }
        return capabilities;
    }

    private static StringSchema endpoint(String description) {
        var schema = new StringSchema();
        schema.format("uri");
        schema.description(description);
        return schema;
    }

    private static Schema<?> model(OpenAPI document, Class<?> type) {
        var resolved = ModelConverters.getInstance(true).resolveAsResolvedSchema(new AnnotatedType(type).resolveAsRef(true));
        resolved.referencedSchemas.forEach(document.getComponents()::addSchemas);
        return resolved.schema;
    }

    private static String componentName(Schema<?> reference) {
        return reference.get$ref().substring("#/components/schemas/".length());
    }

    private static io.swagger.v3.oas.models.headers.Header contentVersion() {
        return header("Current ruleset revision. Send this value as rev on the next request.", new StringSchema());
    }

    private static void removeParameter(Operation operation, String location, String name) {
        if (operation.getParameters() != null) {
            operation.getParameters().removeIf(parameter -> location.equals(parameter.getIn()) && name.equals(parameter.getName()));
        }
    }
}
