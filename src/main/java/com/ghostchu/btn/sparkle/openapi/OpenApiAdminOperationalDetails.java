package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;

import java.util.List;
import java.util.Map;

import static com.ghostchu.btn.sparkle.openapi.OpenApiAdminDetails.describe;
import static com.ghostchu.btn.sparkle.openapi.OpenApiAdminDetails.error;
import static com.ghostchu.btn.sparkle.openapi.OpenApiAdminDetails.fields;
import static com.ghostchu.btn.sparkle.openapi.OpenApiAdminDetails.filter;
import static com.ghostchu.btn.sparkle.openapi.OpenApiAdminDetails.required;

final class OpenApiAdminOperationalDetails {
    private static final String GROUP_NOT_FOUND = "The community group does not exist.";
    private static final String LOCATION_NOT_FOUND = "The GeoIP blacklist entry does not exist.";
    private static final String SYNC_TARGET_NOT_FOUND = "The GitHub synchronization target does not exist.";
    private static final String ALERT_NOT_FOUND = "The version alert rule does not exist.";

    private OpenApiAdminOperationalDetails() {
    }

    static void customize(OpenAPI document, String route, Operation operation) {
        switch (route) {
            case "GET /afdian" ->
                    describe(operation, "Returns Afdian synchronization configuration, credential presence, linked accounts, recent donations and licenses.");
            case "PUT /afdian/settings" -> {
                describe(operation, "Updates the Afdian account, API URL, credential and automatic synchronization setting. The response reports whether a token is configured.");
                fields(document, operation, Map.of(
                        "userId", "Afdian creator account identifier, up to 128 characters after trimming.",
                        "accessToken", "Optional replacement Afdian token, up to 4096 characters after trimming. Blank preserves the current token unless clearToken is true.",
                        "clearToken", "True removes the saved Afdian token.",
                        "apiBaseUrl", "Afdian HTTP or HTTPS API base URL with no query or fragment.",
                        "syncEnabled", "Whether automatic Afdian order synchronization runs."));
                required(document, operation, List.of("apiBaseUrl"));
                error(operation, "400", "The account identifier, API base URL, or replacement token is invalid.");
            }
            case "POST /afdian/sync" -> {
                describe(operation, "Synchronizes Afdian orders immediately, including when automatic synchronization is disabled. The result reports scanned pages, orders and updated bindings.");
                error(operation, "409", "An Afdian synchronization is already running.");
                error(operation, "502", "The Afdian API request failed or returned incomplete order data.");
                error(operation, "503", "The Afdian integration is not configured.");
            }
            case "GET /afdian/message-license-import" ->
                    describe(operation, "Returns the latest message-history import state and counts for scanned dialogs, processed messages, and license outcomes.");
            case "POST /afdian/message-license-import" -> {
                describe(operation, "Starts a background scan of Afdian dialogs for historically issued PeerBanHelper licenses. Poll the GET operation for progress and outcomes.");
                fields(document, operation, Map.of(
                        "authToken", "Afdian session credential used for this scan, 1 to 512 ASCII letters, digits, underscores or hyphens.",
                        "verificationPrivateKey", "Optional PEM key of up to 16384 characters. Sparkle derives the verification keys from this value or uses its configured signing key."));
                required(document, operation, List.of("authToken"));
                error(operation, "400", "The session credential is invalid or the supplied license verification key could not be read.");
                error(operation, "409", "A message-history import is already running.");
            }
            case "GET /afdian/message-license-import/pending" ->
                    describe(operation, "Lists imported licenses that still need to be linked to a completed Afdian order, with the license identifier, Afdian account and issue time.");
            case "POST /afdian/message-license-import/match" -> {
                describe(operation, "Links a pending historical license to a completed order for its Afdian account.");
                fields(document, operation, Map.of(
                        "licenseId", "UUID of the pending imported license.",
                        "orderId", "Order number of a completed order for the same Afdian account."));
                required(document, operation, List.of("licenseId", "orderId"));
                error(operation, "400", "The license or order number is invalid, or no completed order matches the Afdian account.");
                error(operation, "409", "The license is no longer awaiting a match.");
            }
            case "GET /community-groups" ->
                    describe(operation, "Returns configured public-link and GitHub community groups, their teams and whether the GitHub credential is set.");
            case "PUT /community-groups/settings" -> {
                describe(operation, "Updates the GitHub community API base URL and shared credential, returning whether the credential is configured.");
                fields(document, operation, Map.of(
                        "personalAccessToken", "Optional replacement GitHub token of up to 4096 characters. A blank value preserves the credential unless clearToken is true.",
                        "clearToken", "True clears the GitHub community credential.",
                        "apiBaseUrl", "HTTP or HTTPS base URL for the GitHub community integration, with no query or fragment."));
                required(document, operation, List.of("apiBaseUrl"));
                error(operation, "400", "The GitHub community settings or API URL are invalid.");
            }
            case "POST /community-groups", "PUT /community-groups/{id}" -> {
                describe(operation, route.startsWith("PUT")
                        ? "Replaces the selected group's localized text, destination, display settings and team assignments."
                        : "Creates a localized public-link or GitHub community entry.");
                fields(document, operation, Map.of(
                        "slug", "Unique slug of up to 128 letters, digits, dots, underscores or hyphens, stored in lowercase.",
                        "type", "GITHUB for organization teams, or LINK for an external destination.",
                        "titleZh", "Chinese group title, up to 255 characters. Supply at least one localized title.",
                        "titleEn", "English group title, up to 255 characters. Supply at least one localized title.",
                        "descriptionZh", "Chinese description, up to 5000 characters.",
                        "descriptionEn", "English description, up to 5000 characters.",
                        "url", "Group destination. Required for LINK groups.",
                        "githubOrganization", "GitHub organization slug, required for GITHUB groups.",
                        "sortOrder", "Display ordering from -10000 to 10000.",
                        "teams", "Team slugs and display names. At least one team is required for a GITHUB group."));
                required(document, operation, List.of("slug", "type"));
                error(operation, "400", "The group slug, type, localized text, destination, teams, or sort order is invalid.");
                error(operation, "409", "A group already uses this slug.");
                if (route.startsWith("PUT")) {
                    error(operation, "404", GROUP_NOT_FOUND);
                }
            }
            case "DELETE /community-groups/{id}" -> {
                describe(operation, "Removes the community group configuration and its team assignments from Sparkle.");
                error(operation, "404", GROUP_NOT_FOUND);
            }
            case "POST /community-groups/validate-teams" -> {
                describe(operation, "Looks up team slugs in a GitHub organization and returns each resolved team ID, slug and display name.");
                fields(document, operation, Map.of(
                        "organization", "GitHub organization containing the requested teams.",
                        "teamSlugs", "One or more team slugs to look up in this organization."));
                required(document, operation, List.of("organization", "teamSlugs"));
                error(operation, "400", "The organization or team slugs are missing or invalid.");
                error(operation, "403", "The caller lacks administrator access or GitHub denied the team lookup.");
                error(operation, "404", "GitHub could not locate the requested organization team.");
                error(operation, "409", "GitHub rejected the lookup as a conflict or failed validation.");
                error(operation, "502", "GitHub could not be reached or returned an unusable response.");
                error(operation, "503", "The GitHub community credential is not configured.");
            }
            case "GET /geoip-city-blacklist" ->
                    describe(operation, "Lists city-level GeoIP blacklist entries in ID order with configured location names, enable flags and generated CIDR counts.");
            case "GET /geoip-city-blacklist/status" ->
                    describe(operation, "Returns the current GeoIP blacklist generation status, including progress and the last completion information.");
            case "POST /geoip-city-blacklist/refresh" ->
                    describe(operation, "Starts background CIDR generation from the configured city blacklist. If generation is already running, schedules another pass and returns current status.");
            case "GET /geoip-city-blacklist/{id}/generated-content" -> {
                describe(operation, "Returns the cached generated CIDR text for a city blacklist entry. Content is an empty string until the entry has generated output.");
                error(operation, "404", LOCATION_NOT_FOUND);
            }
            case "POST /geoip-city-blacklist", "PUT /geoip-city-blacklist/{id}" -> {
                describe(operation, route.startsWith("PUT")
                        ? "Updates an existing city and its enable flag, resets the generated counts and requests regeneration."
                        : "Adds a city to the configured blacklist and requests CIDR generation.");
                fields(document, operation, Map.of(
                        "countryCode", "Two-letter country code, normalized to uppercase. Blank or omitted uses CN.",
                        "province", "Province name, 1 to 100 characters after trimming.",
                        "city", "City name, 1 to 100 characters after trimming.",
                        "enabled", "Whether this city contributes to the generated blacklist."));
                required(document, operation, List.of("province", "city"));
                error(operation, "400", "The country code, province, or city is invalid.");
                error(operation, "409", "An entry already exists for this country, province, and city.");
                if (route.startsWith("PUT")) {
                    error(operation, "404", LOCATION_NOT_FOUND);
                }
            }
            case "DELETE /geoip-city-blacklist/{id}" -> {
                describe(operation, "Deletes the city blacklist entry and its cached text, then requests background regeneration.");
                error(operation, "404", LOCATION_NOT_FOUND);
            }
            case "GET /github-sync" ->
                    describe(operation, "Returns the scheduled sync expression, GitHub credential presence, available rule sources and configured repository targets.");
            case "PUT /github-sync/settings" -> {
                describe(operation, "Changes scheduled GitHub rule synchronization and optionally rotates or clears its credential. The schedule reloads after the settings are saved.");
                fields(document, operation, Map.of(
                        "schedule", "Six-field Spring cron expression. A single hyphen disables scheduled GitHub synchronization.",
                        "personalAccessToken", "Optional replacement GitHub credential. Blank preserves the saved credential unless clearToken is true.",
                        "clearToken", "True clears the saved GitHub credential."));
                required(document, operation, List.of("schedule"));
                error(operation, "400", "The schedule is missing or its cron expression is invalid.");
            }
            case "POST /github-sync/targets", "PUT /github-sync/targets/{id}" -> {
                describe(operation, route.startsWith("PUT")
                        ? "Updates the selected destination and the rule sources assembled into its file."
                        : "Creates a GitHub repository file destination for one or more enabled rule sources.");
                fields(document, operation, Map.of(
                        "name", "Display name of this synchronization target, up to 128 characters.",
                        "repositoryOwner", "GitHub repository owner or organization, up to 100 characters.",
                        "repositoryName", "GitHub repository name, up to 100 characters.",
                        "branchName", "Destination branch, up to 255 characters.",
                        "filePath", "Repository-relative destination file path, up to 1024 characters, without whitespace, a leading or trailing slash, or two consecutive dots.",
                        "enabled", "Whether this target participates in synchronization.",
                        "sourceIds", "One or more available rule source identifiers from the GitHub synchronization settings."));
                required(document, operation, List.of("name", "repositoryOwner", "repositoryName", "branchName", "filePath", "sourceIds"));
                error(operation, "400", "The destination is invalid or a requested rule source is missing, unknown, or unavailable.");
                error(operation, "409", "Another target writes to the same repository, branch, and file.");
                if (route.startsWith("PUT")) {
                    error(operation, "404", SYNC_TARGET_NOT_FOUND);
                }
            }
            case "DELETE /github-sync/targets/{id}" -> {
                describe(operation, "Removes the configured synchronization target. Existing files in the destination repository remain in place.");
                error(operation, "404", SYNC_TARGET_NOT_FOUND);
            }
            case "POST /github-sync/run" ->
                    describe(operation, "Runs enabled GitHub synchronization targets. Inspect each result for success, messages, and commit IDs when available.");
            case "POST /github-sync/targets/{id}/run" -> {
                describe(operation, "Runs the selected enabled target. A GitHub write failure appears in the result with success=false.");
                error(operation, "400", "The target is disabled.");
                error(operation, "404", SYNC_TARGET_NOT_FOUND);
            }
            default -> customizeSettings(document, route, operation);
        }
    }

    private static void customizeSettings(OpenAPI document, String route, Operation operation) {
        switch (route) {
            case "GET /dashboard" ->
                    describe(operation, "Returns the current system sample, up to seven days of history, JVM metrics, account and rule counts, and recent BTN activity.");
            case "GET /config" ->
                    describe(operation, "Returns effective settings for the BTN protocol version range, feature switches, swarm statistics, homepage access and the contact email template.");
            case "PUT /config" -> {
                describe(operation, "Updates the combined runtime settings. For an individual settings form, use the corresponding /api/admin/settings operation.");
                fields(document, operation, Map.of(
                        "protocolMinVersion", "Lowest supported BTN protocol version, at least 1.",
                        "protocolMaxVersion", "Highest supported BTN protocol version, at least protocolMinVersion and at most 10000.",
                        "swarmStatisticsRefreshMinutes", "Minutes between swarm statistics refreshes, from 1 to 10080.",
                        "swarmStatisticsWindowDays", "Swarm statistics aggregation window, from 1 to 90 days.",
                        "userContactEmailSubjectTemplate", "Non-blank email subject template containing {{title}}, up to 255 characters.",
                        "userContactEmailBodyTemplate", "Non-blank email body template containing {{content}}, up to 20000 characters."));
                error(operation, "400", "The protocol version range, statistics interval or window, or contact email template violates its limits.");
            }
            case "PUT /btn" -> {
                describe(operation, "Updates named BTN runtime settings across configuration groups. The result includes the effective values and value source.");
                fields(document, operation, Map.of("values", "Settings keyed by the names returned by GET /api/admin/btn. Encode each value as a string in its declared format."));
                error(operation, "400", "A configuration key is unrecognized, a value is invalid, or the requested values conflict.");
            }
            case "GET /footer-config" ->
                    describe(operation, "Returns localized footer text, link columns, visibility settings, metric controls and support buttons.");
            case "PUT /footer-config" -> {
                describe(operation, "Saves footer content and visibility settings. Supply an empty supportButtons list to hide the default support button.");
                fields(document, operation, Map.of(
                        "disclaimerZh", "Chinese footer disclaimer, up to 20000 characters.",
                        "disclaimerEn", "English footer disclaimer, up to 20000 characters.",
                        "icp", "ICP filing registration number, up to 128 characters.",
                        "columns", "Up to 12 columns, each with at least one localized title and up to 30 links.",
                        "supportButtons", "Up to 12 support buttons in display order. Each requires at least one localized image description and valid link and image URLs."));
                error(operation, "400", "Footer content exceeds its bounds or contains an invalid link, label, or support button.");
            }
            case "GET /homepage-statistics" ->
                    describe(operation, "Returns each homepage statistics module's enable flag, interval, refresh activity, schedule, and last outcome.");
            case "PUT /homepage-statistics/config" -> {
                describe(operation, "Updates one or more homepage refresh modules. Each module has a refresh interval of 1 to 10080 minutes. Omitted modules retain their settings.");
                fields(document, operation, Map.of("modules", "One or more module updates. Use the module identifiers returned by GET /api/admin/homepage-statistics."));
                required(document, operation, List.of("modules"));
                error(operation, "400", "No module changes were provided, a specified module is unknown, or a refresh interval is out of bounds.");
            }
            case "POST /homepage-statistics/refresh" -> {
                describe(operation, "Requests an immediate background refresh of one homepage module or all modules. Returns current status so callers can poll for completion.");
                fields(document, operation, Map.of("module", "A module identifier from GET /api/admin/homepage-statistics. Omit or use all to request a full refresh."));
                error(operation, "400", "The requested module does not exist.");
                error(operation, "409", "The IP flag statistics module was requested explicitly while disabled.");
            }
            case "GET /settings/statistics" ->
                    describe(operation, "Returns the swarm statistics enable flag, refresh interval in minutes and aggregation window in days.");
            case "PUT /settings/statistics" -> {
                describe(operation, "Updates swarm statistics settings. Other runtime settings retain their existing values.");
                fields(document, operation, Map.of(
                        "enabled", "Whether swarm statistics refreshes are enabled.",
                        "refreshMinutes", "Minutes between refreshes, from 1 to 10080.",
                        "windowDays", "Aggregation window, from 1 to 90 days."));
                required(document, operation, List.of("refreshMinutes", "windowDays"));
                error(operation, "400", "The refresh interval or aggregation window is out of bounds.");
            }
            case "GET /settings/homepage-display" ->
                    describe(operation, "Returns visibility settings for the homepage network traffic display and its individual metrics.");
            case "PUT /settings/homepage-display" -> {
                describe(operation, "Updates homepage network traffic visibility. Each staff-only flag independently restricts its metric to staff.");
                fields(document, operation, Map.of(
                        "enabled", "Whether the homepage network traffic display is enabled.",
                        "reportedStaffOnly", "Restrict reported transfer totals to staff.",
                        "confirmedStaffOnly", "Restrict confirmed transfer totals to staff.",
                        "activityStaffOnly", "Restrict traffic activity metrics to staff.",
                        "averageLossStaffOnly", "Restrict average loss metrics to staff.",
                        "totalLossStaffOnly", "Restrict total loss metrics to staff."));
            }
            case "GET /settings/contact-template" ->
                    describe(operation, "Returns the subject and body templates used when delivering a user contact email.");
            case "PUT /settings/contact-template" -> {
                describe(operation, "Updates both user contact email templates. The title and content placeholders are substituted during delivery.");
                fields(document, operation, Map.of(
                        "subject", "Non-blank subject template containing {{title}}, up to 255 characters.",
                        "body", "Non-blank body template containing {{content}}, up to 20000 characters."));
                required(document, operation, List.of("subject", "body"));
                error(operation, "400", "A required placeholder is missing or the subject or body exceeds its length limit.");
            }
            case "GET /settings/features" ->
                    describe(operation, "Returns the current site feature switch for client discovery.");
            case "PUT /settings/features" ->
                    describe(operation, "Enables or disables client discovery without changing the remaining site settings.");
            case "GET /swarm-statistics/status" ->
                    describe(operation, "Returns swarm refresh configuration, current activity, and whether the most recently completed data is stale.");
            case "POST /swarm-statistics/refresh" ->
                    describe(operation, "Requests a background swarm statistics refresh and returns current status. A disabled or already active refresh does not start another run.");
            case "GET /user-contact-emails" -> {
                describe(operation, "Lists contact email delivery audit entries, most recent first, including sender, recipient, subject and originating request metadata.");
                filter(operation, "keyword", "Matches the sender or recipient name or email, subject, originating IP address, or user agent.");
                filter(operation, "size", "Requested page size. The effective size is between 1 and 100.");
            }
            case "POST /messages" -> {
                describe(operation, "Sends one staff message or broadcasts to active accounts. Returns a dispatch ID, count of recipients and remaining dispatch quota.");
                fields(document, operation, Map.of(
                        "subject", "Non-blank subject, up to 500 characters after normalization.",
                        "content", "Non-blank message body, up to 20000 characters after trimming.",
                        "category", "Notification category used to apply recipient preferences.",
                        "recipientId", "Optional Sparkle recipient ID. Omit to broadcast to active accounts.",
                        "systemIdentity", "True uses the Sparkle BTN sender identity.",
                        "forceEmail", "True requests email delivery regardless of the recipient's email preference."));
                required(document, operation, List.of("subject", "content", "category"));
                error(operation, "400", "The message fields or category are invalid, or the selected recipient is the caller.");
                error(operation, "404", "The sender or selected recipient does not exist.");
                error(operation, "409", "No selected recipients can receive this notification.");
                error(operation, "429", "The sender already reached the daily limit of 15 message dispatches.");
            }
            default -> customizeMembershipAndAlerts(document, route, operation);
        }
    }

    private static void customizeMembershipAndAlerts(OpenAPI document, String route, Operation operation) {
        switch (route) {
            case "GET /memberships/supporter" ->
                    describe(operation, "Returns the contribution threshold for earning the supporter role, as a decimal CNY amount.");
            case "PUT /memberships/supporter" -> {
                describe(operation, "Updates the contribution threshold used for supporter role eligibility.");
                fields(document, operation, Map.of("thresholdCny", "Decimal CNY amount from 0 to 1000000000 with at most two fractional digits."));
                required(document, operation, List.of("thresholdCny"));
                error(operation, "400", "The CNY amount is missing, out of range or has more than two fractional digits.");
            }
            case "GET /memberships/license" ->
                    describe(operation, "Returns the base currency, qualifying donation amount, license validity period and whether a signing key is configured.");
            case "GET /memberships/license-revocations" -> {
                describe(operation, "Lists revoked PeerBanHelper license fingerprints and their audit metadata. The effective page size is between 1 and 100.");
                filter(operation, "size", "Requested page size. The effective size is between 1 and 100.");
            }
            case "POST /memberships/sync" ->
                    describe(operation, "Synchronizes configured membership providers that offer a history API. The count includes successful providers.");
            case "POST /memberships/{provider}/sync" -> {
                describe(operation, "Synchronizes the selected provider's historical transactions and reports the local and remote record counts.");
                error(operation, "400", "The provider key is unsupported.");
                error(operation, "409", "The selected provider has no history API, or its synchronization is already running.");
                error(operation, "502", "The history provider failed to return usable data.");
                error(operation, "503", "The provider's API settings or credentials are not configured.");
            }
            case "GET /version-alerts" ->
                    describe(operation, "Lists software version notification rules with match settings, enable flags, email templates and update metadata.");
            case "POST /version-alerts", "PUT /version-alerts/{id}" -> {
                describe(operation, route.startsWith("PUT")
                        ? "Replaces the existing version alert rule and reloads the active rule list."
                        : "Creates a client version alert rule used to match reported User-Agent values and notify affected users.");
                fields(document, operation, Map.of(
                        "name", "Rule name, up to 255 characters after trimming.",
                        "enabled", "Whether the rule participates in automatic version checks.",
                        "product", "Client product name matched in User-Agent, up to 100 characters.",
                        "versionRequirement", "NPM-style semantic version requirement, up to 255 characters.",
                        "severity", "INFO, WARNING, or SECURITY. Defaults to WARNING for an omitted or unrecognized value.",
                        "subject", "Non-blank email subject template, up to 500 characters.",
                        "body", "Non-blank email body template, up to 50000 characters.",
                        "oncePerUser", "Whether an automatic alert is delivered at most once per account for this rule."));
                required(document, operation, List.of("name", "product", "versionRequirement", "subject", "body"));
                error(operation, "400", "A required rule field is absent, too long, or the semantic version requirement is invalid.");
                if (route.startsWith("PUT")) {
                    error(operation, "404", ALERT_NOT_FOUND);
                }
            }
            case "DELETE /version-alerts/{id}" ->
                    describe(operation, "Removes the version alert rule from future evaluations. Repeating the deletion for the same ID succeeds.");
            case "POST /version-alerts/{id}/match" -> {
                describe(operation, "Evaluates a sample User-Agent against this rule without sending email. The result includes the extracted version when present.");
                fields(document, operation, Map.of("userAgent", "Sample User-Agent string. A missing or unmatched product version yields matched=false."));
                error(operation, "404", ALERT_NOT_FOUND);
            }
            case "POST /version-alerts/{id}/test" -> {
                describe(operation, "Evaluates a sample User-Agent and sends a test email if it matches. The response is the recorded test delivery.");
                fields(document, operation, Map.of(
                        "recipient", "Valid email address for the test delivery.",
                        "userAgent", "Sample User-Agent containing a product version that matches the rule."));
                required(document, operation, List.of("recipient", "userAgent"));
                error(operation, "400", "The recipient email is invalid or the sample User-Agent does not match the rule.");
                error(operation, "404", ALERT_NOT_FOUND);
                error(operation, "502", "The test email could not be delivered.");
            }
            case "GET /version-alerts/deliveries" -> {
                describe(operation, "Returns recent automatic and test version alert delivery records, newest first, with outcome information.");
                filter(operation, "limit", "Requested record count, default 100. The effective count is between 1 and 200.");
            }
            default -> {
                // Newly added operations retain Spring MVC metadata until their behavior is documented.
            }
        }
    }
}
