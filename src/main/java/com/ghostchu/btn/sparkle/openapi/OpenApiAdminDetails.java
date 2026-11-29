package com.ghostchu.btn.sparkle.openapi;

import com.ghostchu.btn.sparkle.constants.MemberPlatform;
import com.ghostchu.btn.sparkle.service.btn.AdminBtnConfigGroups;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Schema;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class OpenApiAdminDetails {
    private static final String ADMIN = "/api/admin";
    private static final String RULE_TYPE = "Supported rule types are ip_denylist, peer_id, client_name, port, and script.";
    private static final String SUSPENSION_ERROR = "A suspension requires a reason of at most 500 characters. An automatic restore time must be in the future.";
    private static final String USER_NOT_FOUND = "The Sparkle account does not exist.";
    private static final String APP_NOT_FOUND = "The BTN application does not exist.";
    private static final String COMMENT_NOT_FOUND = "The IP query comment does not exist.";
    private static final Map<String, String> IDS = Map.ofEntries(
            Map.entry("users", "Numeric Sparkle account ID."),
            Map.entry("userapps", "Numeric BTN application ID from the administration listing."),
            Map.entry("rules", "Numeric manual BTN rule ID."),
            Map.entry("tasks", "Task identifier from the current task status listing."),
            Map.entry("modules", "Analysis module identifier from the module listing."),
            Map.entry("ip-query-comments", "Numeric IP query comment ID."),
            Map.entry("notices", "Numeric notice identifier."),
            Map.entry("navigation", "Navigation item identifier from the navigation listing."),
            Map.entry("community-groups", "Numeric community group ID."),
            Map.entry("geoip-city-blacklist", "Numeric GeoIP city blacklist entry ID."),
            Map.entry("github-sync", "Numeric GitHub synchronization target ID."),
            Map.entry("version-alerts", "Version alert rule identifier from the rules listing."));

    private OpenApiAdminDetails() {
    }

    static void customize(OpenAPI document) {
        document.getPaths().forEach((path, item) -> {
            if (path.startsWith(ADMIN + "/")) {
                String adminPath = path.substring(ADMIN.length());
                item.readOperationsMap().forEach((method, operation) -> {
                    documentParameters(adminPath, operation);
                    customize(document, method + " " + adminPath, operation);
                });
            }
        });
    }

    private static void customize(OpenAPI document, String route, Operation operation) {
        switch (route) {
            case "GET /users" -> {
                describe(operation, "Searches account IDs, email addresses, and nicknames. Results are sorted by registration time, newest first.");
                filter(operation, "keyword", "Case-insensitive partial email or nickname match, or an exact numeric account ID.");
                filter(operation, "status", "Filter by active or banned. Omit for all accounts.");
                filter(operation, "role", "Filter by assigned role. The user filter returns accounts whose only role is user.");
                filter(operation, "size", "Requested page size. The effective size is between 1 and 100.");
            }
            case "POST /users", "PUT /users/{id}" -> {
                boolean update = route.startsWith("PUT");
                describe(operation, update
                        ? "Updates profile, privacy and roles. Send previousRoles to reject overwriting a concurrent role change."
                        : "Creates a local account with public profile and privacy settings. The base user role is included.");
                fields(document, operation, Map.of(
                        "email", "Account email, trimmed and converted to lowercase. Maximum 255 characters.",
                        "nickname", "Display name. Maximum 255 characters after trimming.",
                        "avatarUrl", "Avatar URL. A missing or blank value uses the default avatar.",
                        "roles", "Assigned roles. Supported roles are user, admin, moderator, and supporter.",
                        "role", "Legacy single-role input used when roles is omitted.",
                        "previousRoles", "Optional role list read before editing. The server compares it with the current roles."));
                required(document, operation, List.of("email", "nickname"));
                error(operation, "400", update
                        ? "The email, nickname, or roles are invalid, or the caller tried to remove their own administrator role."
                        : "The email, nickname, or roles are invalid.");
                error(operation, "409", update
                        ? "The email belongs to another account or previousRoles no longer matches."
                        : "The email is already registered.");
                if (update) {
                    error(operation, "404", USER_NOT_FOUND);
                }
            }
            case "POST /users/{id}/ban" -> {
                describe(operation, "Changes account suspension. The response includes the effective suspension state.");
                fields(document, operation, Map.of(
                        "banned", "Use true to suspend the account or false to restore it.",
                        "reason", "Reason for the suspension. Required when banned is true.",
                        "unbanAt", "Optional future date-time for automatic restoration."));
                error(operation, "400", SUSPENSION_ERROR + " Administrators cannot suspend their own account.");
                error(operation, "404", USER_NOT_FOUND);
            }
            case "POST /users/{id}/points" -> {
                describe(operation, "Applies a signed points adjustment and returns the updated account.");
                fields(document, operation, Map.of(
                        "amount", "Nonzero signed 64-bit delta encoded as a decimal string. A negative amount subtracts points.",
                        "reason", "Required audit reason, 1 to 500 characters after trimming."));
                required(document, operation, List.of("amount", "reason"));
                error(operation, "400", "The amount or reason is invalid, or the adjusted balance would be negative or exceed the supported range.");
                error(operation, "404", USER_NOT_FOUND);
            }
            case "DELETE /users/{id}" -> {
                describe(operation, "All personal API tokens associated with a deleted account are revoked.");
                error(operation, "400", "The selected account is the caller's own account or a protected system account.");
                error(operation, "404", USER_NOT_FOUND);
                error(operation, "409", "The account still owns applications or could not be deleted.");
            }
            case "GET /userapps" -> {
                describe(operation, "Searches application ID, display name and installation ID. Results normally appear newest first. With banDays, results are sorted by ban count in that window.");
                filter(operation, "keyword", "Partial match against the public application ID, display name or installation ID.");
                filter(operation, "banDays", "Optional rolling window of 1, 3, or 7 days. The response includes the corresponding ban count as a decimal string.");
                filter(operation, "ownerId", "Numeric Sparkle user ID of the application owner.");
                filter(operation, "status", "Filter by active or banned. Omit for all applications.");
                error(operation, "400", "banDays must be 1, 3, or 7 when supplied.");
            }
            case "POST /userapps", "PUT /userapps/{id}" -> {
                boolean update = route.startsWith("PUT");
                describe(operation, update
                        ? "Updates the display name, owner, BTN Bypass setting, and optional suspension."
                        : "Creates a BTN application for an existing account and returns credentials for the client.");
                fields(document, operation, Map.of(
                        "ownerId", "Numeric Sparkle user ID of the application owner.",
                        "comment", "Application display name. Maximum 100 characters after trimming.",
                        "btnBypass", "Whether BTN Bypass applies to the application.",
                        "banned", "When provided, sets the new suspension state.",
                        "bannedReason", "Reason for the suspension.",
                        "unbanAt", "Optional future date-time for automatic restoration."));
                required(document, operation, List.of("ownerId", "comment"));
                error(operation, "400", "The owner or display name is invalid." + (update ? " " + SUSPENSION_ERROR : ""));
                if (update) {
                    error(operation, "404", APP_NOT_FOUND);
                }
            }
            case "POST /userapps/{id}/reset-secret" -> {
                describe(operation, "Select the application with its numeric ID from GET /api/admin/userapps.");
                error(operation, "404", APP_NOT_FOUND);
            }
            case "POST /userapps/{id}/ban" -> {
                describe(operation, "Suspends the application and returns its effective status. Send banned=false to restore it.");
                fields(document, operation, Map.of(
                        "banned", "Use false to restore the application. True or an omitted field suspends it.",
                        "reason", "Reason for suspension. Required when suspending an application.",
                        "unbanAt", "Optional future date-time for automatic restoration."));
                error(operation, "400", SUSPENSION_ERROR);
                error(operation, "404", APP_NOT_FOUND);
            }
            case "DELETE /userapps/{id}" -> {
                describe(operation, "Deletes the BTN application addressed by its numeric row ID.");
                error(operation, "404", APP_NOT_FOUND);
                error(operation, "409", "Historical data still references the application, or the application could not be deleted.");
            }
            case "GET /rules" -> {
                describe(operation, "Searches rule categories and content. Results are sorted by descending rule ID.");
                filter(operation, "keyword", "Partial match against the category or rule content.");
                filter(operation, "type", RULE_TYPE);
            }
            case "POST /rules", "PUT /rules/{id}" -> {
                describe(operation, "Saves a categorized manual BTN rule. Category and content are trimmed.");
                fields(document, operation, Map.of(
                        "type", RULE_TYPE,
                        "category", "Rule category displayed in generated rules. Maximum 255 characters.",
                        "content", "Non-blank text interpreted according to the rule type."));
                required(document, operation, List.of("type", "category", "content"));
                error(operation, "400", "The rule type is unsupported, or the category or content is invalid.");
                if (route.startsWith("PUT")) {
                    error(operation, "404", "The manual rule does not exist.");
                }
            }
            case "DELETE /rules/{id}" -> {
                describe(operation, "Removes a stored manual BTN rule by numeric ID. Subsequent ruleset generation uses the remaining rules.");
                error(operation, "404", "The manual rule does not exist.");
            }
            case "GET /rules/summary" -> describe(operation, "Returns a rule count for each supported type.");
            case "GET /rules/generated-content" -> describe(operation, "Each rule section begins with a category comment followed by the saved denylist text.");
            case "GET /storage/tables" -> describe(operation, "Reports database relation sizes, TimescaleDB policy state and disk space information.");
            case "PUT /storage/hypertables/{schema}/{table}/compression-policy" -> {
                describe(operation, "Enables, replaces or removes the selected hypertable's compression policy and returns its current storage settings.");
                fields(document, operation, Map.of(
                        "enabled", "Whether the compression policy is enabled.",
                        "compressAfterDays", "Age of chunks eligible for compression, from 1 to 36500 days when enabled.",
                        "scheduleHours", "Interval between scheduled compression jobs, from 1 to 720 hours when enabled.",
                        "segmentBy", "Comma-separated column names used to group compressed rows.",
                        "orderBy", "Column ordering used within each compressed segment."));
                error(operation, "400", "The relation is not a hypertable or a policy limit, column, or ordering is invalid.");
                error(operation, "409", "TimescaleDB could not update the compression policy.");
            }
            case "PUT /storage/hypertables/{schema}/{table}/retention-policy" -> {
                describe(operation, "Enables, replaces or removes the selected hypertable's retention policy and returns its current storage settings.");
                fields(document, operation, Map.of(
                        "enabled", "Whether the retention policy is enabled.",
                        "dropAfterDays", "Age of chunks eligible for removal, from 1 to 36500 days when enabled.",
                        "scheduleHours", "Interval between scheduled retention jobs, from 1 to 720 hours when enabled."));
                error(operation, "400", "The relation is not a hypertable or a policy age or schedule is out of range.");
                error(operation, "409", "TimescaleDB could not update the retention policy.");
            }
            case "POST /storage/ban-history/preview-delete" -> {
                describe(operation, "Returns eligible chunk counts for a hypertable or an eligible row count for a plain table.");
                fields(document, operation, Map.of("cutoff", "Required past or current date-time used to select old ban history."));
                required(document, operation, List.of("cutoff"));
                error(operation, "400", "The cutoff is missing or in the future.");
                error(operation, "409", "The server could not inspect the TimescaleDB chunks.");
            }
            case "POST /storage/ban-history/delete" -> {
                describe(operation, "Returns the number of removed chunks or rows and schedules a refresh of ban history statistics.");
                fields(document, operation, Map.of(
                        "cutoff", "Required past or current cutoff. A hypertable drops eligible chunks ending at or before the cutoff.",
                        "confirmation", "Exact confirmation phrase DELETE BAN_HISTORY."));
                required(document, operation, List.of("cutoff", "confirmation"));
                error(operation, "400", "The cutoff is missing or in the future, or the confirmation phrase is incorrect.");
            }
            case "GET /tasks" ->
                    describe(operation, "Lists scheduled, event-driven and startup tasks with current activity, last result and recent execution history on this server.");
            case "POST /tasks/{id}/run" -> {
                describe(operation, "Starts an eligible scheduled task immediately. The response confirms acceptance, and subsequent status requests report execution.");
                error(operation, "400", "The task is event-driven, a startup task, or otherwise unavailable for manual execution.");
                error(operation, "404", "The task ID does not exist.");
                error(operation, "409", "The task is disabled or already running.");
            }
            case "GET /modules" -> describe(operation, "Lists analysis modules, their scheduling settings and module-specific settings fields.");
            case "PUT /modules/{id}" -> {
                describe(operation, "Updates a module's enabled state, schedule and named configuration values. The response reflects the effective settings.");
                fields(document, operation, Map.of("values", "Settings keyed by the module field names from the module listing. Encode each value using the documented field type."));
                error(operation, "400", "A module field name or value is invalid.");
                error(operation, "404", "The analysis module does not exist.");
            }
            case "POST /modules/{id}/run" -> {
                describe(operation, "Starts an enabled analysis module asynchronously and returns its ID.");
                error(operation, "400", "The analysis module is disabled.");
                error(operation, "404", "The analysis module does not exist.");
                error(operation, "409", "The analysis module is already running.");
            }
            case "GET /ip-query-comments" -> {
                describe(operation, "Searches comment contents and IDs. The scope filter matches comments on networks contained in the supplied IP address or CIDR.");
                filter(operation, "keyword", "Partial content match, or an exact numeric comment ID.");
                filter(operation, "status", "Optional moderation state. Accepted values are PENDING, APPROVED, REJECTED, and FAILED.");
                filter(operation, "includeDeleted", "Include soft-deleted comments when true.");
                error(operation, "400", "The IP scope or moderation status is invalid.");
            }
            case "POST /ip-query-comments" -> {
                describe(operation, "Creates a comment in the selected IP scope. An omitted author uses the system identity. An omitted moderation status defaults to APPROVED.");
                fields(document, operation, Map.of(
                        "scope", "IPv4, IPv6 or CIDR scope for the comment.",
                        "authorUserId", "Optional Sparkle user ID as a decimal string.",
                        "moderationStatus", "Initial moderation state. PENDING requires enabled AI moderation."));
                required(document, operation, List.of("scope", "content"));
                error(operation, "404", "The selected author does not exist.");
                error(operation, "409", "The requested moderation status is PENDING and AI moderation is disabled.");
            }
            case "GET /ip-query-comments/{id}" -> {
                describe(operation, "Returns the current comment and its previous revisions.");
                error(operation, "404", COMMENT_NOT_FOUND);
            }
            case "PUT /ip-query-comments/{id}" -> {
                describe(operation, "Changes comment content or moderation status. Include the last known revision to detect concurrent edits.");
                fields(document, operation, Map.of("revision", "Optional current revision from the previous read."));
                error(operation, "404", COMMENT_NOT_FOUND);
                error(operation, "409", "The comment is deleted, its revision changed, or AI moderation is disabled for the requested PENDING state.");
            }
            case "DELETE /ip-query-comments/{id}" -> {
                describe(operation, "Soft-deletes the comment and returns its updated detail. Administrators can restore it.");
                error(operation, "404", COMMENT_NOT_FOUND);
            }
            case "POST /ip-query-comments/{id}/restore" -> {
                describe(operation, "Restores a soft-deleted comment and returns the current detail.");
                error(operation, "404", COMMENT_NOT_FOUND);
            }
            case "POST /ip-query-comments/{id}/reaudit" -> {
                describe(operation, "Queues the current revision for another AI moderation review.");
                error(operation, "404", COMMENT_NOT_FOUND);
                error(operation, "409", "The comment is deleted or AI moderation is disabled.");
            }
            case "GET /content-moderation" ->
                    describe(operation, "Returns the moderation dictionary and its activation state, version and moderation counters.");
            case "PUT /content-moderation" -> {
                describe(operation, "Replaces the moderation dictionary. Enabling matching requires at least one dictionary entry.");
                fields(document, operation, Map.of("version", "Current dictionary version as a decimal string from the settings response."));
                error(operation, "409", "The dictionary changed after the specified version was read.");
            }
            case "GET /ai-moderation" ->
                    describe(operation, "Returns AI moderation and IP comment settings, provider credential presence, and queue metrics.");
            case "PUT /ai-moderation/settings" ->
                    describe(operation, "Updates the moderation provider, review rubric, retry settings, and avatar review options.");
            case "PUT /ai-moderation/comments" ->
                    describe(operation, "Updates whether IP comments can be written or viewed, their maximum length, and the per-account hourly limit.");
            case "POST /ai-moderation/test" -> {
                describe(operation, "Reviews sample content against the configured AI moderation provider and returns its decision, categories, and confidence.");
                error(operation, "502", "The moderation provider did not return a usable decision.");
            }
            case "POST /ai-moderation/comments/requeue" -> {
                describe(operation, "Enqueues IP query comments again for moderation and returns the number enqueued.");
                error(operation, "409", "AI moderation is disabled.");
            }
            case "POST /ai-moderation/jobs/retry" -> {
                describe(operation, "Retries failed moderation jobs. The optional contentType limits which jobs are retried.");
                filter(operation, "contentType", "Optional moderation content type, such as COMMENT, USERNAME or AVATAR. Omit to retry failed jobs of all types.");
            }
            case "GET /mail/settings" ->
                    describe(operation, "Returns mail server and sender settings, whether passwords are configured, and reply ingestion status.");
            case "PUT /mail/settings" ->
                    describe(operation, "Updates SMTP delivery, POP3 reply ingestion, and sender identities. Use the clear-password controls to remove stored credentials.");
            case "POST /mail/settings/test-smtp" -> {
                describe(operation, "Sends a test email to the requested address using the saved SMTP settings and system sender.");
                error(operation, "502", "The configured SMTP server did not deliver the test message.");
            }
            case "POST /mail/settings/test-pop3" -> {
                describe(operation, "Tests a connection with the saved POP3 settings.");
                error(operation, "400", "POP3 reply ingestion is disabled or incompletely configured.");
                error(operation, "502", "Connecting or authenticating to the configured POP3 server failed.");
            }
            case "POST /mail/settings/scan" -> {
                describe(operation, "Runs an immediate POP3 reply scan and returns import status and counts.");
                error(operation, "400", "POP3 reply ingestion is disabled or incompletely configured.");
                error(operation, "409", "POP3 reply scanning is already running.");
                error(operation, "502", "The mail server did not complete the scan.");
            }
            case "GET /notices" ->
                    describe(operation, "Returns notices including enabled, scheduled and expired entries.");
            case "POST /notices", "PUT /notices/{id}" -> {
                describe(operation, "Saves localized notice content, placement and display window. Set sendInbox to also send an inbox notification for an enabled notice.");
                if (route.startsWith("PUT")) {
                    error(operation, "404", "The notice does not exist.");
                }
            }
            case "DELETE /notices/{id}" -> {
                describe(operation, "Deletes the notice and removes it from future page loads. Previously sent inbox messages remain available.");
                error(operation, "404", "The notice does not exist.");
            }
            case "GET /navigation" ->
                    describe(operation, "Returns the navigation configuration for staff, including entries hidden on the public site.");
            case "POST /navigation" -> describe(operation, "Adds a custom navigation entry.");
            case "PUT /navigation/{id}" -> {
                describe(operation, "Updates the selected custom navigation entry or the settings for a built-in entry.");
                error(operation, "404", "The navigation item does not exist.");
            }
            case "DELETE /navigation/{id}" -> {
                describe(operation, "Removes a custom navigation entry.");
                error(operation, "400", "Built-in navigation entries cannot be deleted.");
                error(operation, "404", "The navigation item does not exist.");
            }
            case "GET /ban-submissions" -> {
                describe(operation, "Lists events detected by the BTN ban replay guard, with optional application, event type, status, and time filters.");
                filter(operation, "appId", IDS.get("userapps"));
                filter(operation, "kind", "Use replay for replayed submissions or repeated for detected repeated targets. Omit for either kind.");
                filter(operation, "status", "Optional current event status. Supported values are blocking, observing, quiet, and replayed.");
                filter(operation, "since", "Inclusive last-seen lower bound. The server clamps it to the current replay window.");
                filter(operation, "until", "Inclusive last-seen upper bound.");
            }
            case "DELETE /ban-submissions" ->
                    describe(operation, "Clears recorded replay events and returns the number removed.");
            case "GET /ban-submissions/ranking" ->
                    describe(operation, "Ranks applications by replay event counts within the current replay lookback window.");
            case "GET /exports" -> describe(operation, "Returns export limits, retention, download speed, storage pool limits and localized instructions.");
            case "PUT /exports" -> {
                describe(operation, "Updates data export limits and instructions. Supply all numeric limits as positive integers.");
                fields(document, operation, Map.of(
                        "maxRows", "Maximum number of rows in one export.",
                        "maxFileMiB", "Maximum archive size in MiB.",
                        "retentionHours", "Hours before the archive expires.",
                        "downloadMbps", "Download speed limit in megabits per second.",
                        "dailySlots", "Number of exports an eligible account can request per day.",
                        "poolMiB", "Archive storage pool size in MiB. Must be at least maxFileMiB.",
                        "promptZh", "Chinese user-facing export instructions.",
                        "promptEn", "English user-facing export instructions."));
                error(operation, "400", "One or more export limits or localized prompts are invalid.");
            }
            case "GET /database-config" -> {
                describe(operation, "Lists persisted configuration with source and effective override indicators. Sensitive values are masked.");
                filter(operation, "keyword", "Partial match against a configuration key or stored value.");
                filter(operation, "group", "Exact configuration group from the configuration summary.");
            }
            case "GET /database-config/summary" -> describe(operation, "Reports configuration counts, groups and last update time.");
            case "POST /database-config/migrate" -> describe(operation, "Imports supported default configuration and reports how many entries were scanned, inserted, updated or skipped.");
            case "PUT /database-config" -> {
                describe(operation, "Updates an existing editable configuration entry. A higher-priority environment value can still determine the effective setting.");
                error(operation, "400", "The key or value is invalid, the entry is sensitive, or the value fails validation for that setting.");
                error(operation, "404", "The configuration key does not exist.");
            }
            case "GET /btn" -> describe(operation, "Lists BTN runtime configuration, applicable per-field limits, and whether each value is overridden or configured.");
            case "GET /btn/editors" -> describe(operation, "Returns a map from BTN configuration key to its administration page path.");
            case "GET /btn/groups/{group}", "PUT /btn/groups/{group}" -> {
                describe(operation, "Targets a group of settings associated with one BTN administration form.");
                error(operation, "404", "The BTN configuration group does not exist.");
                if (route.startsWith("PUT")) {
                    error(operation, "400", "No settings were supplied, a setting belongs to a different form, or a value is invalid.");
                }
            }
            case "GET /flarum-integration" -> describe(operation, "Returns whether a shared Flarum credential is configured, with its last update metadata when available.");
            case "PUT /flarum-integration/token" -> {
                describe(operation, "Replaces or clears the Flarum integration credential. The response reports its configuration status.");
                fields(document, operation, Map.of(
                        "token", "Replacement shared credential, at least 16 characters after trimming.",
                        "clearToken", "True clears the credential and takes precedence over token."));
                error(operation, "400", "The replacement credential is missing or too short.");
            }
            case "GET /memberships" -> describe(operation, "Returns member platform settings and credential-presence indicators.");
            case "PUT /memberships/{provider}" -> {
                describe(operation, "Updates the selected member platform, including its currency, fallback exchange rate and supported credentials.");
                fields(document, operation, Map.of("exchangeRate", "Positive fallback exchange rate as a decimal string. The default is 1."));
                error(operation, "400", "The provider or a supplied setting is invalid.");
            }
            case "PUT /memberships/currency" -> {
                describe(operation, "Updates the base currency, refreshes exchange rates and recalculates transaction amounts.");
                fields(document, operation, Map.of(
                        "baseCurrency", "Base currency code of 3 to 8 ASCII letters, normalized to uppercase.",
                        "exchangeRateApiUrl", "HTTP or HTTPS URL template with the literal {currency} placeholder."));
                required(document, operation, List.of("baseCurrency", "exchangeRateApiUrl"));
                error(operation, "400", "The currency code or exchange rate URL template is invalid.");
                error(operation, "502", "The exchange rate provider could not be reached or returned unusable rates.");
            }
            case "GET /memberships/transactions" -> {
                describe(operation, "Returns transaction ledger entries filtered by provider, keyword, type, status, remote presence and occurrence date range.");
                filter(operation, "keyword", "Matches external transaction IDs, external account IDs or names, SKU, or product name.");
                filter(operation, "type", "Optional transaction kind. Supported values are PRODUCT and DONATION.");
                filter(operation, "status", "Exact transaction status recorded by the membership ledger.");
                filter(operation, "remotePresent", "Filter by whether the transaction is present at the remote platform.");
                filter(operation, "occurredFrom", "Inclusive lower bound on transaction occurrence time.");
                filter(operation, "occurredTo", "Inclusive upper bound on transaction occurrence time.");
                error(operation, "400", "The provider or transaction type is unsupported.");
            }
            case "GET /memberships/reconciliation" -> {
                describe(operation, "Returns recent synchronization runs and reconciliation audit events, optionally filtered by provider.");
                filter(operation, "limit", "Requested count for each result list. The effective limit is between 1 and 200.");
                error(operation, "400", "The provider filter is unsupported.");
            }
            case "GET /memberships/licenses" -> {
                describe(operation, "Lists issued licenses for administrative review by account, provider, keyword, status or source type.");
                filter(operation, "btnUserId", "Positive Sparkle account ID, including imported licenses later linked to that account.");
                filter(operation, "keyword", "Matches a license UUID, source order number, external account ID, plan ID, or Sparkle account ID.");
                filter(operation, "status", "Optional license state. Supported values are ALL, ACTIVE, EXPIRED, and REVOKED.");
                filter(operation, "sourceType", "Optional issuance source. Supported values are PRODUCT and DONATION.");
                error(operation, "400", "The account ID, provider, source type, or license status is invalid.");
            }
            case "PUT /memberships/license" -> {
                describe(operation, "Updates the donation threshold, validity period and optional license signing key.");
                fields(document, operation, Map.of(
                        "donationLicenseAmount", "Minimum qualifying donation in the base currency, encoded as a decimal string.",
                        "validYears", "Validity period for newly issued licenses, from 1 to 1000 years.",
                        "privateKey", "Optional replacement signing key.",
                        "clearPrivateKey", "True removes the configured signing key."));
                required(document, operation, List.of("donationLicenseAmount", "validYears"));
                error(operation, "400", "The donation amount must be greater than zero and at most 1000000. The validity period or signing key may also be invalid.");
            }
            case "POST /memberships/license-revocations" -> {
                describe(operation, "Revokes a license by issued license ID or license key. Issued licenses can also be deleted or have their issuance slot returned.");
                fields(document, operation, Map.of(
                        "licenseId", "UUID of an issued license. Supply this or licenseKey.",
                        "licenseKey", "PeerBanHelper license key. Supply this or licenseId.",
                        "reason", "Non-blank revocation reason, up to 500 characters after trimming.",
                        "returnSlot", "When true, returns the issuance slot of an issued license if it has not already been returned.",
                        "delete", "When true, removes the issued license from the active records."));
                required(document, operation, List.of("reason"));
                error(operation, "400", "The license selection or revocation reason is invalid, or the requested options require an issued license.");
                error(operation, "409", "An unmatched historical license needs reconciliation or a returned slot before deletion, or its payload could not be read.");
            }
            default -> OpenApiAdminOperationalDetails.customize(document, route, operation);
        }
    }

    private static void documentParameters(String path, Operation operation) {
        if (operation.getParameters() == null) {
            return;
        }
        String resource = path.split("/", 3)[1];
        for (var parameter : operation.getParameters()) {
            String description = switch (parameter.getName()) {
                case "id" -> IDS.get(resource);
                case "size" -> "Requested page size. The effective size is between 1 and 100.";
                case "group" -> "btn".equals(resource)
                        ? "BTN configuration group. Supported IDs are " + String.join(", ", AdminBtnConfigGroups.GROUPS) + "."
                        : null;
                case "schema" -> "PostgreSQL schema name shown in the storage overview.";
                case "table" -> "TimescaleDB hypertable name shown in the storage overview.";
                case "provider" -> "Case-insensitive membership provider key. Known keys are "
                        + Arrays.stream(MemberPlatform.values()).map(Enum::name).collect(Collectors.joining(", ")) + ".";
                default -> null;
            };
            if (description != null) {
                parameter.setDescription(description);
            }
        }
    }

    static void describe(Operation operation, String detail) {
        String current = operation.getDescription();
        String generated = operation.getSummary() + ".";
        if (current == null || current.isBlank() || current.equals(generated)) {
            operation.setDescription(detail);
        } else if (current.startsWith(generated + " Requires an administrator")) {
            operation.setDescription(detail + current.substring(generated.length()));
        } else {
            operation.setDescription(current + " " + detail);
        }
    }

    static void filter(Operation operation, String name, String description) {
        if (operation.getParameters() != null) {
            operation.getParameters().stream()
                    .filter(parameter -> name.equals(parameter.getName()))
                    .forEach(parameter -> parameter.setDescription(description));
        }
    }

    static void error(Operation operation, String status, String description) {
        OpenApiRouteDetails.addError(operation, status, description);
        operation.getResponses().get(status).setDescription(description);
    }

    static void fields(OpenAPI document, Operation operation, Map<String, String> descriptions) {
        Schema<?> schema = requestSchema(document, operation);
        if (schema != null && schema.getProperties() != null) {
            descriptions.forEach((key, description) -> {
                Schema<?> field = schema.getProperties().get(key);
                if (field != null) {
                    field.setDescription(description);
                }
            });
        }
    }

    static void required(OpenAPI document, Operation operation, List<String> required) {
        Schema<?> schema = requestSchema(document, operation);
        if (schema != null && schema.getProperties() != null) {
            required.stream().filter(schema.getProperties()::containsKey).forEach(schema::addRequiredItem);
        }
    }

    private static Schema<?> requestSchema(OpenAPI document, Operation operation) {
        var body = operation.getRequestBody();
        if (body == null || body.getContent() == null || body.getContent().get(OpenApiRouteDetails.JSON) == null) {
            return null;
        }
        Schema<?> schema = body.getContent().get(OpenApiRouteDetails.JSON).getSchema();
        if (schema == null || schema.get$ref() == null) {
            return schema;
        }
        String ref = schema.get$ref();
        return document.getComponents().getSchemas().get(ref.substring(ref.lastIndexOf('/') + 1));
    }
}
