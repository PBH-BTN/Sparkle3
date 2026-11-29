package com.ghostchu.btn.sparkle.openapi;

import com.ghostchu.btn.sparkle.controller.ping.dto.BtnConfig;
import com.ghostchu.btn.sparkle.controller.ping.dto.BtnRuleset;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem.HttpMethod;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static com.ghostchu.btn.sparkle.openapi.OpenApiConfiguration.BTN_APP_ID;
import static com.ghostchu.btn.sparkle.openapi.OpenApiConfiguration.BTN_APP_SECRET;
import static com.ghostchu.btn.sparkle.openapi.OpenApiConfiguration.BTN_INSTALLATION_ID;
import static com.ghostchu.btn.sparkle.openapi.OpenApiConfiguration.BTN_QUERY_APP_ID;
import static com.ghostchu.btn.sparkle.openapi.OpenApiConfiguration.BTN_QUERY_APP_SECRET;
import static com.ghostchu.btn.sparkle.openapi.OpenApiConfiguration.BTN_QUERY_INSTALLATION_ID;
import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.*;

final class OpenApiBtnDetails {
    private static final String CREDENTIALS = " Send BTN application credentials. For automatic registration or login, when enabled, "
            + "send the installation ID with the placeholder pair example-app-id and example-app-secret. "
            + "Legacy credential placements are listed under security.";
    private static final String POW = " When proof of work is enabled for this capability, obtain a new challenge and send its ID "
            + "and Base64-encoded nonce in the X-BTN-PowID and X-BTN-PowSolution headers.";
    private static final String WRITE_FORBIDDEN = "The credential fields are missing, the BTN application has been suspended, "
            + "or the required proof-of-work challenge was missing, invalid, expired, or already solved.";
    private static final String COMMENT_FORBIDDEN = WRITE_FORBIDDEN
            + " Publishing also requires an eligible, active Sparkle account that owns the application.";
    private static final String APP_UNKNOWN = "The supplied credentials did not resolve to a BTN application.";
    private static final String IP_EXAMPLE = "192.0.2.1";
    private static final String IPV6_EXAMPLE = "2001:db8::1";
    private static final String SCOPE_EXAMPLE = "2001:db8::/64";
    private static final String QUERY_SCOPE = "IPv4 or IPv6 address, or an IPv4 /8–/32 or IPv6 /32–/128 CIDR.";
    private static final String COMMENT_SCOPE = "A single address or CIDR. Supported comment prefixes are IPv4 /32, /24, and /16, "
            + "and IPv6 /64, /60, /56, /52, /50, /48, and /32. A single address or other valid query prefix uses IPv4 /24 or IPv6 /56.";
    private static final String HASH_EXAMPLE = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824";
    private static final String EXAMPLE_ORIGIN = "https://sparkle.example";
    private static final String EXAMPLE_ID = "123e4567-e89b-42d3-a456-426614174000";

    private OpenApiBtnDetails() {
    }

    static void customize(OpenAPI document, String path, HttpMethod method, Operation operation) {
        switch (path) {
            case "/ping/captcha/createSession" -> challenge(operation);
            case "/ping/config" -> configuration(document, operation);
            case "/ping/heartbeat" -> heartbeat(operation);
            case "/ping/syncBanHistory" -> submit(operation, true);
            case "/ping/syncSwarm" -> submit(operation, false);
            case "/ping/ruleIpDenylist" -> rules(operation, true);
            case "/ping/ruleIpAllowlist" -> rules(operation, false);
            case "/ping/rulePeerIdentity" -> identityRules(document, operation);
            case "/ping/queryIp", "/ping/queryIp/widget/data" -> queryIp(operation, path.endsWith("/widget/data"));
            case "/ping/queryIp/lookup" -> lookup(operation);
            case "/ping/queryIp/comments" -> {
                if (method == HttpMethod.GET) {
                    listComments(operation);
                } else {
                    createComment(operation);
                }
            }
            case "/ping/queryIp/comments/{id}" -> changeComment(operation, method == HttpMethod.PUT);
            case "/ping/queryIp/commentCounts" -> commentCounts(operation);
            default -> {
                return;
            }
        }
        operation.getSecurity().removeIf(requirement -> requirement.containsKey(BTN_INSTALLATION_ID)
                || requirement.containsKey(BTN_QUERY_INSTALLATION_ID));
        if (!path.equals("/ping/captcha/createSession")) {
            operation.addSecurityItem(require(BTN_APP_ID).addList(BTN_APP_SECRET).addList(BTN_INSTALLATION_ID));
            operation.addSecurityItem(require(BTN_QUERY_APP_ID).addList(BTN_QUERY_APP_SECRET).addList(BTN_QUERY_INSTALLATION_ID));
        }
        describeParameter(operation, "X-BTN-PowID", "ID returned by GET /ping/captcha/createSession. Required when this capability enables proof of work.", EXAMPLE_ID);
        describeParameter(operation, "X-BTN-PowSolution", "Standard Base64 of the nonce bytes supplied with X-BTN-PowID.", null);
    }

    private static void challenge(Operation operation) {
        operation.setDescription("Creates an unauthenticated proof-of-work challenge usable for capabilities that enable proof of work. "
                + "Decode challengeBase64, append the chosen nonce bytes, and hash the combined bytes using algorithm. "
                + "The digest must start with difficultyBits zero bits. The server invalidates the challenge after a valid solution or after twenty minutes.");
        success(operation, "A fresh proof-of-work challenge and its expiry time.", Map.of(
                "id", EXAMPLE_ID,
                "challengeBase64", "AAECAwQFBgcICQoLDA0ODw==",
                "difficultyBits", 20, "algorithm", "SHA-256",
                "expireAt", 1782130800000L));
        operation.getResponses().get("200").addHeaderObject("Cache-Control",
                header("Challenges must be fetched fresh.", new StringSchema().example("no-cache")));
    }

    private static void configuration(OpenAPI document, Operation operation) {
        operation.setDescription("Returns the allowed BTN protocol-version range, feature endpoints, and proof-of-work requirements. "
                + "Sparkle substitutes the selected root URL into templated endpoints. Set forceRoute to chinamainland or global "
                + "to override source-IP routing. Suspended applications can still retrieve configuration."
                + CREDENTIALS);
        describeParameter(operation, "forceRoute", "Use chinamainland for the mainland-optimized URL or global for the main URL. "
                + "Omission and unrecognized values use the source IP and server settings.", "global");
        var reference = model(document, BtnConfig.class);
        Schema<?> schema = document.getComponents().getSchemas().get(componentName(reference));
        schema.getProperties().get("min_protocol_version").setDescription("Lowest supported BTN protocol version.");
        schema.getProperties().get("max_protocol_version").setDescription("Highest supported BTN protocol version.");
        schema.getProperties().get("proof_of_work_captcha").setDescription("Location of the proof-of-work challenge endpoint.");
        schema.addProperty("ability", capabilities());
        operation.getResponses().addApiResponse("200", response("BTN client configuration for the application.", JSON, reference)
                .addHeaderObject("Cache-Control", header("Revalidate configuration before using a cached response.", new StringSchema().example("no-cache"))));
        success(operation, "BTN client configuration for the application.", Map.of("min_protocol_version", 20,
                "max_protocol_version", 20, "ability", Map.of(
                        "submit_bans", Map.of("config_key", "submit_bans", "endpoint", EXAMPLE_ORIGIN + "/ping/syncBanHistory",
                                "interval", 900000, "random_initial_delay", 15000, "pow_captcha", true),
                        "reconfigure", Map.of("config_key", "reconfigure", "interval", 3600000,
                                "random_initial_delay", 600000, "version", EXAMPLE_ID)),
                "proof_of_work_captcha", Map.of("endpoint", EXAMPLE_ORIGIN + "/ping/captcha/createSession")));
        error(operation, "403", "The request did not supply a complete BTN credential.");
        error(operation, "404", APP_UNKNOWN);
    }

    private static void heartbeat(Operation operation) {
        operation.setDescription("Records one heartbeat for the application and returns the source IP observed by Sparkle. "
                + "Send a JSON object. The server accepts ifaddr for client compatibility and records the observed address."
                + CREDENTIALS + POW);
        requestExample(operation, "Heartbeat request. ifaddr carries the client's local interface address when supplied.",
                Map.of("ifaddr", "192.168.1.12"));
        success(operation, "The externally observed source IP address.", Map.of("external_ip", IP_EXAMPLE));
        error(operation, "403", WRITE_FORBIDDEN);
        error(operation, "404", APP_UNKNOWN);
    }

    private static void submit(Operation operation, boolean bans) {
        operation.setDescription(bans
                ? "Accepts a batch of ban reports from the BTN application. Sparkle drops records with non-public addresses or "
                    + "content rejected by moderation and records client discovery from the remaining observations." + CREDENTIALS + POW
                : "Accepts a batch of swarm observations from the BTN application. Sparkle drops records with non-public addresses "
                    + "or client names rejected by moderation. The remaining observations update swarm history and client discovery."
                    + CREDENTIALS + POW);
        operation.getResponses().addApiResponse("200", new ApiResponse().description(
                bans ? "Ban batch processed. No per-record results are returned." : "Swarm batch processed. No per-record results are returned."));
        Object example = bans ? Map.of("bans", List.of(Map.ofEntries(
                Map.entry("ban_at", "2026-01-01T12:00:00Z"), Map.entry("peer_ip", IP_EXAMPLE),
                Map.entry("peer_port", 51413), Map.entry("peer_id", "-EX0001-abcdefgh1234"),
                Map.entry("peer_client_name", "Example client"), Map.entry("peer_progress", 0.4),
                Map.entry("peer_flag", "I"), Map.entry("torrent_identifier", "0123456789abcdef0123456789abcdef01234567"),
                Map.entry("torrent_is_private", false), Map.entry("torrent_size", 1048576),
                Map.entry("from_peer_traffic", 1024), Map.entry("to_peer_traffic", 4096),
                Map.entry("downloader_progress", 1.0), Map.entry("module", "example-module"),
                Map.entry("rule", "example-rule"), Map.entry("description", "Example ban"),
                Map.entry("structured_data", "{\"observations\":3}"))))
                : Map.of("swarms", List.of(Map.ofEntries(
                        Map.entry("torrent_identifier", "0123456789abcdef0123456789abcdef01234567"),
                        Map.entry("torrent_is_private", false), Map.entry("torrent_size", 1048576),
                        Map.entry("downloader", "Example downloader"), Map.entry("downloader_progress", 1.0),
                        Map.entry("peer_ip", IPV6_EXAMPLE), Map.entry("peer_port", 51413),
                        Map.entry("peer_id", "-EX0001-abcdefgh1234"), Map.entry("peer_client_name", "Example client"),
                        Map.entry("peer_progress", 0.7), Map.entry("to_peer_traffic", 4096),
                        Map.entry("to_peer_traffic_offset", 1024), Map.entry("from_peer_traffic", 1024),
                        Map.entry("from_peer_traffic_offset", 512), Map.entry("first_time_seen", "2026-01-01T11:59:00Z"),
                        Map.entry("last_time_seen", "2026-01-01T12:00:00Z"), Map.entry("peer_last_flags", "I"))));
        requestExample(operation, bans ? "Object with a bans array. Report structured_data as JSON-encoded text."
                : "Object with a swarms array of peer observations, with cumulative traffic counts and their increments in bytes.", example);
        error(operation, "403", WRITE_FORBIDDEN);
        error(operation, "404", APP_UNKNOWN);
    }

    private static void rules(Operation operation, boolean denylist) {
        String name = denylist ? "denylist" : "allowlist";
        operation.setDescription("Returns the current BTN IP " + name + " as plain text. Providers may include comments. "
                + "Send the last revision in rev. A matching revision returns 204 and the current version header. "
                + "BTN application authentication is optional. A resolved, active application may receive points for the fetch." + POW);
        describeParameter(operation, "rev", "Previously received X-BTN-ContentVersion value. Use an empty value for a first fetch.", "");
        var response = response("The current " + name + " text.", TEXT, new StringSchema())
                .addHeaderObject("X-BTN-ContentVersion", revisionHeader(HASH_EXAMPLE));
        response.getContent().get(TEXT).setExample("# Example " + name + "\n192.0.2.0/24\n2001:db8::/32\n");
        operation.getResponses().addApiResponse("200", response);
        operation.getResponses().addApiResponse("204", new ApiResponse().description("The supplied revision equals the current revision. No body is returned.")
                .addHeaderObject("X-BTN-ContentVersion", revisionHeader(HASH_EXAMPLE)));
        error(operation, "403", "This rules capability requires proof of work and the challenge was missing, invalid, expired, or already solved.");
    }

    private static void identityRules(OpenAPI document, Operation operation) {
        operation.setDescription("Returns peer ID, client name, port, and script rules grouped by category. The current implementation "
                + "always returns the ruleset and its revision, even when rev matches. BTN application authentication is optional. "
                + "A resolved, active application may receive points for a rules fetch." + POW);
        describeParameter(operation, "rev", "Required compatibility parameter. The current implementation returns the complete ruleset for every value.", "12345678");
        operation.getResponses().addApiResponse("200", response("Peer identity rules and their current revision.", JSON, model(document, BtnRuleset.class))
                .addHeaderObject("X-BTN-ContentVersion", revisionHeader("12345678")));
        success(operation, "Peer identity rules and their current revision.", Map.of("version", "12345678", "ip", Map.of(),
                "peer_id", Map.of(), "client_name", Map.of(), "port", Map.of("example-category", List.of(51413)), "script", Map.of()));
        error(operation, "403", "This rules capability requires proof of work and the challenge was missing, invalid, expired, or already solved.");
    }

    private static void queryIp(Operation operation, boolean widget) {
        operation.setDescription((widget
                ? "Returns the IP statistics consumed by the embedded BTN widget. This route uses the application credential without a proof-of-work challenge."
                : "Returns the legacy BTN IP statistics for an address or CIDR. Results include recent ban, swarm, traffic, and torrent aggregates, "
                    + "plus plain-text labels and details suitable for clients that localize labels.")
                + CREDENTIALS + (widget ? "" : POW));
        describeParameter(operation, "ip", QUERY_SCOPE, IP_EXAMPLE);
        success(operation, "IP statistics for the requested scope and the instance's configured windows.", ipStatisticsExample());
        error(operation, "400", "The address or CIDR is invalid.");
        error(operation, "403", widget ? "The request did not supply a complete BTN credential."
                : "The credential fields are missing or the required proof-of-work challenge was missing, invalid, expired, or already solved.");
        error(operation, "404", APP_UNKNOWN);
    }

    private static void lookup(Operation operation) {
        operation.setDescription("Returns the detailed IP lookup for an address or CIDR together with canComment. "
                + "The publishing flag depends on instance policy, application suspension, and owner eligibility."
                + CREDENTIALS + POW);
        describeParameter(operation, "query", QUERY_SCOPE, IP_EXAMPLE);
        success(operation, "Detailed lookup results and the application's eligibility to publish comments.",
                Map.of("canComment", true, "lookup", lookupExample()));
        error(operation, "400", "The address or CIDR is invalid.");
        readErrors(operation);
    }

    private static void listComments(Operation operation) {
        operation.setDescription("Lists visible comments for the address or CIDR and returns the current comment policy. "
                + "When comments are hidden, the page is empty. Eligible owners can see their own pending comments. "
                + "Visible avatars use absolute URLs based on BTN routing. The browser API supplies reply quotes."
                + CREDENTIALS + POW);
        describeParameter(operation, "scope", COMMENT_SCOPE, SCOPE_EXAMPLE);
        describeParameter(operation, "page", "One-based page number. Values below 1 are treated as 1.", 1);
        describeParameter(operation, "size", "Page size is clamped to the inclusive range 1 to 50.", 20);
        operation.getParameters().stream().filter(parameter -> "size".equals(parameter.getName()))
                .forEach(parameter -> parameter.getSchema().setMaximum(BigDecimal.valueOf(50)));
        success(operation, "A page of visible comments, its normalized scope, and the account's effective comment policy.", null);
        error(operation, "400", "The supplied comment scope is invalid.");
        readErrors(operation);
    }

    private static void createComment(Operation operation) {
        operation.setDescription("Publishes a new comment with the application owner's identity. To reply, supply parentId for a visible, "
                + "approved comment. A reply takes its scope from the parent. Submitted content is reviewed when moderation is enabled."
                + CREDENTIALS + POW);
        requestExample(operation, "Scope and comment text with an optional parent comment ID. " + COMMENT_SCOPE,
                Map.of("scope", SCOPE_EXAMPLE, "content", "Example observation"));
        success(operation, "The new comment with its moderation state and revision.", null);
        error(operation, "400", "The request body, comment scope, or text is invalid.");
        error(operation, "403", COMMENT_FORBIDDEN);
        error(operation, "404", "The application could not be authenticated or the parent comment does not exist or is unavailable.");
        error(operation, "409", "IP comments are currently closed.");
        error(operation, "422", "The text was rejected by the content moderation policy.");
        error(operation, "429", "The application owner reached the configured per-hour comment limit.");
    }

    private static void changeComment(Operation operation, boolean edit) {
        operation.setDescription((edit
                ? "Changes the text of a comment owned by the application owner. Supply its last revision to detect concurrent edits. "
                    + "The updated text is reviewed again when moderation is enabled."
                : "Removes a comment owned by the application owner from the discussion. A successful deletion returns no response body.")
                + CREDENTIALS + POW);
        describeParameter(operation, "id", "Numeric comment ID returned by a listing or publication.", 123L);
        error(operation, "403", COMMENT_FORBIDDEN + " Only comments owned by the caller can be changed.");
        error(operation, "404", "The application could not be authenticated or the comment does not exist or was deleted.");
        if (edit) {
            requestExample(operation, "Replacement comment text and optional previous revision.",
                    Map.of("content", "Updated observation", "revision", 1));
            success(operation, "The updated comment with its new revision and moderation state.", null);
            error(operation, "400", "The request body or replacement text is invalid.");
            error(operation, "409", "Comments are closed or the revision changed before the update.");
            error(operation, "422", "The replacement text was rejected by the content moderation policy.");
        } else {
            operation.getResponses().addApiResponse("204", new ApiResponse().description("Comment removed. No body is returned."));
            error(operation, "409", "A concurrent change prevented deletion.");
        }
    }

    private static void commentCounts(Operation operation) {
        operation.setDescription("Counts approved comments covering each of the supplied individual IPv4 or IPv6 addresses, "
                + "including comments on containing CIDRs. Returns zeros when comments are hidden. "
                + "The request limit is applied per application before running the lookup." + CREDENTIALS
                + " The proof-of-work requirement comes from comment_counts_pow_captcha." + POW);
        var addresses = new ArraySchema().items(new StringSchema().description("Individual IPv4 or IPv6 address."));
        addresses.setMinItems(1);
        addresses.setMaxItems(50);
        operation.setRequestBody(new RequestBody().required(true).content(content(JSON, addresses)));
        requestExample(operation, "One to fifty individual addresses. CIDRs and IPv6 zone identifiers are rejected.", List.of(IP_EXAMPLE, IPV6_EXAMPLE));
        var count = new IntegerSchema().format("int64");
        count.setMinimum(BigDecimal.ZERO);
        operation.getResponses().addApiResponse("200", response("Approved comment counts keyed by the input address spelling.",
                JSON, new ObjectSchema().additionalProperties(count)));
        success(operation, "Approved comment counts keyed by the input address spelling.", Map.of(IP_EXAMPLE, 3, IPV6_EXAMPLE, 0));
        error(operation, "400", "The body is invalid, has fewer than one or more than fifty entries, or contains a non-individual IP address.");
        readErrors(operation);
        error(operation, "429", "This application exceeded its configured comment-count rate limit.");
    }

    private static void readErrors(Operation operation) {
        error(operation, "403", "The credential fields are missing or the required proof-of-work challenge was missing, invalid, expired, or already solved.");
        error(operation, "404", APP_UNKNOWN);
    }

    private static Map<String, Object> ipStatisticsExample() {
        return Map.of("color", "#808080", "labels", List.of(), "label_details", List.of(),
                "bans", Map.of("duration", 604_800_000, "total", 0, "records", List.of()),
                "swarms", Map.of("duration", 900_000, "total", 0, "records", List.of(),
                        "concurrent_download_torrents_count", 0, "concurrent_seeding_torrents_count", 0),
                "traffic", Map.of("duration", 604_800_000, "to_peer_traffic", 0, "from_peer_traffic", 0, "share_ratio", 0.0),
                "torrents", Map.of("duration", 604_800_000, "count", 0));
    }

    private static Map<String, Object> lookupExample() {
        return Map.ofEntries(
                Map.entry("input", IP_EXAMPLE), Map.entry("normalizedAddress", IP_EXAMPLE),
                Map.entry("canonicalCidr", IP_EXAMPLE + "/32"), Map.entry("rangeStart", IP_EXAMPLE),
                Map.entry("rangeEnd", IP_EXAMPLE), Map.entry("networkAddress", IP_EXAMPLE),
                Map.entry("ipVersion", 4), Map.entry("prefixLength", 32), Map.entry("totalAddresses", "1"),
                Map.entry("expandedAddress", "192.000.002.001"),
                Map.entry("binaryAddress", "11000000000000000000001000000001"),
                Map.entry("decimalAddress", "3221225985"), Map.entry("reverseDnsName", "1.2.0.192.in-addr.arpa"),
                Map.entry("flags", List.of("DOCUMENTATION")), Map.entry("globallyRoutable", false),
                Map.entry("defaultCommentScope", "192.0.2.0/24"), Map.entry("defaultCommentPrefix", 24),
                Map.entry("commentsCount", 0), Map.entry("commentScopes", List.of(
                        Map.of("prefix", 32, "scope", IP_EXAMPLE + "/32", "selected", false),
                        Map.of("prefix", 24, "scope", "192.0.2.0/24", "selected", true),
                        Map.of("prefix", 16, "scope", "192.0.0.0/16", "selected", false))),
                Map.entry("commentAccess", Map.of("visible", true, "publishingEnabled", true, "moderationEnabled", true,
                        "maxLength", 2000, "hourlyLimit", 10)),
                Map.entry("activity", ipStatisticsExample()), Map.entry("generatedAt", "2026-01-01T12:00:00Z"));
    }

    private static void error(Operation operation, String code, String description) {
        addError(operation, code, description);
        operation.getResponses().get(code).setDescription(description);
    }

    private static void success(Operation operation, String description, Object example) {
        ApiResponse response = operation.getResponses().get("200");
        response.setDescription(description);
        if (example != null) {
            response.getContent().get(JSON).setExample(example);
        }
    }

    private static void requestExample(Operation operation, String description, Object example) {
        operation.getRequestBody().setDescription(description);
        operation.getRequestBody().getContent().get(JSON).setExample(example);
    }

    private static void describeParameter(Operation operation, String name, String description, Object example) {
        if (operation.getParameters() == null) {
            return;
        }
        operation.getParameters().stream().filter(parameter -> parameter.getName().equals(name))
                .forEach(parameter -> {
                    parameter.setDescription(description);
                    if (example != null) {
                        parameter.setExample(example);
                    }
                });
    }

    private static ObjectSchema capabilities() {
        var capabilities = new ObjectSchema();
        capabilities.setDescription("Supported BTN capabilities keyed by their protocol names.");
        for (String name : List.of("submit_bans", "submit_swarm", "heartbeat", "ip_denylist", "ip_allowlist",
                "rule_peer_identity", "ip_query", "reconfigure")) {
            var capability = new ObjectSchema()
                    .addProperty("config_key", new StringSchema().description("Protocol capability key.").example(name));
            if ("reconfigure".equals(name)) {
                capability.addProperty("version", new StringSchema().description("Configuration revision for this server process."));
            } else {
                capability.addProperty("endpoint", endpoint("URL used for this capability."))
                        .addProperty("pow_captcha", new BooleanSchema().description("Whether this capability requires proof of work."));
            }
            if ("ip_query".equals(name)) {
                capability.addProperty("lookup_endpoint", endpoint("Detailed address and CIDR lookup."))
                        .addProperty("comments_endpoint", endpoint("Read or create comments on an address or CIDR."))
                        .addProperty("comment_counts_endpoint", endpoint("Request approved comment counts for a batch of addresses."))
                        .addProperty("iframe_endpoint", endpoint("Browser widget URL."))
                        .addProperty("comment_counts_pow_captcha", new BooleanSchema().description("Whether comment counts require proof of work."));
            } else {
                capability.addProperty("interval", new IntegerSchema().format("int64").description("Recommended request interval in milliseconds."))
                        .addProperty("random_initial_delay", new IntegerSchema().format("int64")
                                .description("Maximum random initial delay in milliseconds."));
            }
            if ("heartbeat".equals(name)) {
                capability.addProperty("multi_if", new BooleanSchema().description("Whether the client may send heartbeats from multiple interfaces."));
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

    private static Header revisionHeader(String example) {
        return header("Current ruleset revision. Preserve the value verbatim for the next request.",
                new StringSchema().example(example));
    }
}
