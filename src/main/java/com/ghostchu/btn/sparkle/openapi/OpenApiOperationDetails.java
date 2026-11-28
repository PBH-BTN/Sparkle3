package com.ghostchu.btn.sparkle.openapi;

import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.PowCaptchaFailureException;
import com.ghostchu.btn.sparkle.exception.RequestPageSizeTooLargeException;
import com.ghostchu.btn.sparkle.exception.TooManyUserApplicationException;
import com.ghostchu.btn.sparkle.exception.UserApplicationBannedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.exception.UserBannedException;
import com.ghostchu.btn.sparkle.exception.UserNotFoundException;
import io.swagger.v3.oas.models.Operation;
import org.springframework.web.method.HandlerMethod;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class OpenApiOperationDetails {
    private static final Pattern WORD_BOUNDARY = Pattern.compile(
            "(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");
    private static final Map<String, String> TOPICS = Map.ofEntries(
            Map.entry("AdminAfdian", "Afdian administration"),
            Map.entry("AdminConfig", "Runtime configuration"),
            Map.entry("AdminLicenseRevocation", "PeerBanHelper license revocations"),
            Map.entry("AdminMailSettings", "Mail server settings"),
            Map.entry("AdminMemberPlatform", "Membership provider administration"),
            Map.entry("AdminRule", "BTN rule administration"),
            Map.entry("AdminUserApplication", "BTN application administration"),
            Map.entry("AdminUserContactEmail", "User contact email audit"),
            Map.entry("Announce", "Tracker compatibility"),
            Map.entry("AfdianApi", "Afdian account binding and licenses"),
            Map.entry("BanHistoryApi", "Ban history"),
            Map.entry("ClientDiscoveryApi", "Client discovery"),
            Map.entry("GithubRegistrationApi", "GitHub registration"),
            Map.entry("HomeApi", "Homepage and session"),
            Map.entry("HomeStatisticsApi", "Homepage statistics"),
            Map.entry("IpQueryApi", "IP lookup and comments"),
            Map.entry("LicenseRevocation", "PeerBanHelper license revocations"),
            Map.entry("MemberPlatformApi", "Membership bindings and licenses"),
            Map.entry("MemberPlatformWebhook", "Membership webhooks"),
            Map.entry("PeerInsightsApi", "Peer insights"),
            Map.entry("PingIpQueryDetails", "BTN IP lookup and comments"),
            Map.entry("PingQueryIp", "BTN IP query"),
            Map.entry("PingRuleIp", "BTN IP rules"),
            Map.entry("PingRulePeerIdentity", "BTN peer identity rules"),
            Map.entry("Spa", "Browser pages"),
            Map.entry("UserApi", "User profiles and privacy"),
            Map.entry("UserApiToken", "User API tokens"),
            Map.entry("UserApiTokenApi", "User API tokens"),
            Map.entry("UserApplicationApi", "BTN applications"),
            Map.entry("UserCareer", "User career statistics"),
            Map.entry("UserTrafficStatistics", "Network and personal traffic")
    );
    private static final Map<String, String> SUMMARIES = Map.ofEntries(
            Map.entry("AccountDeletionApi.status", "Read account deletion status"),
            Map.entry("AccountDeletionApi.reauthorize", "Start GitHub reauthorization for account deletion"),
            Map.entry("AdminBanSubmission.clear", "Clear recorded ban submissions"),
            Map.entry("AdminContentModeration.get", "Read content moderation settings and queue"),
            Map.entry("AdminRule.generatedDenyList", "Download the generated IP denylist"),
            Map.entry("AdminUser.setBanned", "Suspend or restore an account"),
            Map.entry("AdminUserApplication.ban", "Suspend or restore a BTN application"),
            Map.entry("AfdianApi.binding", "Read the Afdian binding"),
            Map.entry("AfdianApi.bind", "Bind an Afdian account"),
            Map.entry("AfdianApi.unbind", "Remove the Afdian binding"),
            Map.entry("AfdianApi.licenses", "List PeerBanHelper licenses and available slots"),
            Map.entry("AfdianApi.generateLicense", "Generate a PeerBanHelper license"),
            Map.entry("Announce.handleAnnounce", "Return an unsupported tracker response"),
            Map.entry("BanHistoryApi.getFilterOptions", "List ban-history module filters"),
            Map.entry("ClientDiscoveryApi.getFilterOptions", "List observed client types"),
            Map.entry("DataExport.enqueue", "Queue a data export"),
            Map.entry("DataExport.download", "Download a completed data export"),
            Map.entry("DataExport.options", "Read data export limits and availability"),
            Map.entry("FlarumIntegration.userByGithub", "Read Flarum data for a GitHub account"),
            Map.entry("GithubRegistrationApi.pending", "Read pending GitHub registration details"),
            Map.entry("GithubRegistrationApi.register", "Complete GitHub registration"),
            Map.entry("HomeApi.session", "Read the current Sparkle account session"),
            Map.entry("HomeApi.home", "Read home activity totals and visibility"),
            Map.entry("HomeStatisticsApi.home", "Read enabled homepage charts"),
            Map.entry("HomeStatisticsApi.companion", "Read companion statistics"),
            Map.entry("HomepageIpFlag.daily", "Read daily IP flag statistics"),
            Map.entry("InboxApi.list", "List inbox messages"),
            Map.entry("InboxApi.conversation", "Read messages in an inbox conversation"),
            Map.entry("InboxApi.markRead", "Mark an inbox message as read"),
            Map.entry("InboxApi.markAllRead", "Mark all inbox messages as read"),
            Map.entry("IpQueryApi.lookup", "Look up an address or CIDR"),
            Map.entry("IpQueryApi.comments", "List visible IP comments"),
            Map.entry("IpQueryApi.create", "Publish an IP comment or reply"),
            Map.entry("IpQueryApi.update", "Edit your IP comment"),
            Map.entry("IpQueryApi.delete", "Delete your IP comment"),
            Map.entry("LicenseRevocation.check", "Check whether a PeerBanHelper license was revoked"),
            Map.entry("MemberPlatformApi.bind", "Bind a membership provider account"),
            Map.entry("MemberPlatformApi.unbind", "Remove a membership provider binding"),
            Map.entry("MemberPlatformApi.licenses", "List PeerBanHelper licenses and available slots"),
            Map.entry("MemberPlatformApi.generateLicense", "Generate a PeerBanHelper license"),
            Map.entry("MemberPlatformWebhook.receiveJson", "Receive a membership provider webhook"),
            Map.entry("MemberPlatformWebhook.receiveForm", "Receive a membership provider webhook"),
            Map.entry("PeerInsightsApi.ban", "Read aggregate peer ban insights"),
            Map.entry("PeerInsightsApi.swarm", "Read aggregate peer swarm insights"),
            Map.entry("PingCaptcha.createSession", "Create a BTN proof-of-work challenge"),
            Map.entry("PingConfig.config", "Read BTN protocol configuration and capabilities"),
            Map.entry("PingHeartbeat.onBansSync", "Report a BTN application heartbeat"),
            Map.entry("PingIpQueryDetails.count", "Count approved comments by IP address"),
            Map.entry("PingQueryIp.queryIp", "Read BTN IP statistics"),
            Map.entry("PingQueryIp.queryIpWidget", "Read BTN IP widget statistics"),
            Map.entry("PingRuleIp.ipDenyList", "Download the current IP denylist"),
            Map.entry("PingRuleIp.ipAllowList", "Download the current IP allowlist"),
            Map.entry("PingRulePeerIdentity.rulePeerIdentity", "Read the peer identity ruleset"),
            Map.entry("PingSubmitBans.onBansSync", "Submit BTN ban history"),
            Map.entry("PingSwarm.onSwarmSync", "Submit BTN swarm observations"),
            Map.entry("Submission.query", "List recent submissions for owned BTN applications"),
            Map.entry("UserApi.profile", "Read your Sparkle profile"),
            Map.entry("UserApi.publicProfile", "Read another user's visible profile"),
            Map.entry("UserApplicationApi.delete", "Delete your BTN application"),
            Map.entry("UserAvatar.proxyUserAvatar", "Resolve a user's visible avatar"),
            Map.entry("UserTrafficStatistics.daily", "List your daily traffic statistics"),
            Map.entry("UserTrafficStatistics.network", "Read network-wide traffic for a date range")
    );
    private static final Map<String, String> DESCRIPTIONS = Map.ofEntries(
            Map.entry("AccountDeletionApi.status", "Returns the current account's deletion state and schedule. A pending request puts final deletion after the seven-day cooling period."),
            Map.entry("AccountDeletionApi.reauthorize", "Saves a deletion intent in the browser session and returns the GitHub authorization URL. A caller using a bearer token must retain the session cookie from this response and carry it through GitHub reauthorization. Deletion takes place only after the same GitHub account authorizes the request."),
            Map.entry("AfdianApi.binding", "Returns Afdian integration readiness and the current account's binding state."),
            Map.entry("AfdianApi.bind", "Uses a completed Afdian order number as proof of ownership to associate the corresponding Afdian account with the caller."),
            Map.entry("AfdianApi.unbind", "Disconnects the caller's Afdian account."),
            Map.entry("AfdianApi.licenses", "Returns licenses already issued to the caller, the configured donation threshold, and remaining license slots."),
            Map.entry("AfdianApi.generateLicense", "Consumes an eligible donation slot and issues a PeerBanHelper license for the caller."),
            Map.entry("AdminStorage.deleteBanHistory", "Permanently deletes eligible ban history before the cutoff. Preview the deletion before sending the required confirmation."),
            Map.entry("AdminUser.delete", "Deletes an account after its owned BTN applications have been removed."),
            Map.entry("AdminUserApplication.resetSecret", "Replaces the application secret and returns the new secret in the response. Existing application clients must update their credential."),
            Map.entry("Announce.handleAnnounce", "This compatibility path returns a bencoded dictionary describing the tracker failure and retry policy."),
            Map.entry("BanHistoryApi.getFilterOptions", "Returns known ban module names that clients can present as filters for ban history searches."),
            Map.entry("BanHistoryApi.queryBanHistory", "Searches ban history accessible to the caller. The request controls filters, sorting, and pagination."),
            Map.entry("ClientDiscoveryApi.getFilterOptions", "Returns the types used to classify observed BitTorrent clients."),
            Map.entry("ClientDiscoveryApi.queryClientDiscovery", "Searches observed BitTorrent client signatures and returns paginated matches."),
            Map.entry("DataExport.download", "Streams the export archive when the current supporter owns the export and the download token is valid. Supports a single HTTP bytes range."),
            Map.entry("DataExport.enqueue", "Queues an XZ-compressed CSV export for the current supporter. The request selects the dataset and its filters. Completion is delivered separately."),
            Map.entry("DataExport.options", "Returns the current supporter's remaining daily export slots and localized export usage limits."),
            Map.entry("FlarumIntegration.userByGithub", "Resolves a GitHub user ID with the server-side Flarum credential. A successful response can report an unbound account. Profile, traffic, points, and ranking visibility follow the integration rules."),
            Map.entry("GithubRegistrationApi.pending", "Returns the GitHub profile already verified in the browser's pending OAuth registration."),
            Map.entry("GithubRegistrationApi.register", "Creates the Sparkle account for the verified GitHub identity in the current pending session, then upgrades that session to an authenticated Sparkle session."),
            Map.entry("HomeApi.home", "Returns ban, application, and swarm counts over several rolling periods and indicates which statistics groups the caller may see."),
            Map.entry("HomeApi.session", "Returns authenticated account data, traffic summary when enabled, and visible navigation. Anonymous requests return authenticated=false. Browser clients should call this before their first write to obtain the XSRF-TOKEN cookie."),
            Map.entry("HomeStatisticsApi.home", "Returns the enabled homepage network statistics for the selected data source and rolling time window."),
            Map.entry("HomeStatisticsApi.companion", "Returns enabled BTN client statistics, including versions and address stack distributions."),
            Map.entry("HomepageIpFlag.daily", "Returns the daily counts for IP flags over the requested inclusive UTC date range when enabled by the instance."),
            Map.entry("InboxApi.delete", "Deletes a message from the caller's inbox. The operation affects the caller's copy."),
            Map.entry("IpQueryApi.lookup", "Returns statistics and classifications for the supplied IPv4 or IPv6 address or CIDR, together with the applicable comment policy."),
            Map.entry("IpQueryApi.comments", "Returns a page of visible comments for the requested address or range, the relevant reply quotes, and the current comment policy."),
            Map.entry("IpQueryApi.create", "Posts a new comment for the supplied address or CIDR. Supplying parentId creates a reply to a visible comment. New content follows the configured moderation policy."),
            Map.entry("IpQueryApi.update", "Updates a comment owned by the caller. Send the last received revision to detect concurrent changes."),
            Map.entry("IpQueryApi.delete", "Removes a comment owned by the caller from the visible discussion."),
            Map.entry("LicenseRevocation.check", "Looks for a revoked license by the digests of its identifying fields. Include only lowercase SHA-256 hexadecimal digests."),
            Map.entry("MailUnsubscribe.options", "Returns the configurable email notification categories associated with the unsubscribe link."),
            Map.entry("MailUnsubscribe.unsubscribe", "Disables email notification for the supplied categories. Mandatory notification categories cannot be disabled."),
            Map.entry("MemberPlatformApi.list", "Returns configured membership providers and the current account's binding and support status for each provider."),
            Map.entry("MemberPlatformApi.bind", "Uses a provider-specific order, receipt or account identifier to link a membership provider to the current account."),
            Map.entry("MemberPlatformApi.unbind", "Disconnects the selected membership provider from the current account."),
            Map.entry("MemberPlatformApi.licenses", "Returns issued PeerBanHelper licenses, the donation threshold, and available license slots for the caller."),
            Map.entry("MemberPlatformApi.generateLicense", "Consumes an eligible provider donation slot and issues a PeerBanHelper license."),
            Map.entry("PeerInsightsApi.ban", "Returns aggregate statistics for peers reported in bans for the selected number of days."),
            Map.entry("PeerInsightsApi.swarm", "Returns aggregate swarm observation statistics for the selected number of days."),
            Map.entry("PingCaptcha.createSession", "Creates a challenge used by BTN capabilities that require proof of work. Solve the challenge before its expiration and send its ID and solution with the target request."),
            Map.entry("PingConfig.config", "Asks for configuration for a BTN application. A credential that matches no application receives reduced anonymous capabilities. Use forceRoute to choose a root URL, or omit it to use automatic routing."),
            Map.entry("PingHeartbeat.onBansSync", "Reports the local interface addresses and returns the public address observed by the server."),
            Map.entry("PingIpQueryDetails.count", "Accepts 1 to 50 individual IPv4 or IPv6 addresses. Returns counts keyed by the supplied address, including approved comments on containing CIDR ranges. Counts are zero when comments are disabled."),
            Map.entry("PingIpQueryDetails.lookup", "Looks up an IPv4 or IPv6 address or a CIDR and returns query detail and whether the authenticated BTN account can publish a comment."),
            Map.entry("PingIpQueryDetails.comments", "Returns paginated comments on the selected IP address or CIDR. Visibility follows the current account and comment moderation policy."),
            Map.entry("PingRuleIp.ipDenyList", "Returns a plain-text list of addresses and CIDRs. If rev is the current X-BTN-ContentVersion value the server returns an empty 204."),
            Map.entry("PingRuleIp.ipAllowList", "Returns a plain-text list of addresses and CIDRs. If rev is the current X-BTN-ContentVersion value the server returns an empty 204."),
            Map.entry("PingRulePeerIdentity.rulePeerIdentity", "Returns rules grouped by category for peer IDs, client names, ports, and scripts. X-BTN-ContentVersion identifies the returned revision."),
            Map.entry("PingSubmitBans.onBansSync", "Accepts a batch of peer-ban events from a BTN application. A successful response confirms that the report was accepted."),
            Map.entry("PingSwarm.onSwarmSync", "Accepts a batch of peers observed by a BTN application. A successful response confirms that the report was accepted."),
            Map.entry("Submission.query", "Returns recent reports associated with the caller's BTN applications. Select a dataset and a supported rolling window."),
            Map.entry("SwarmTrackerApi.querySwarmTracker", "Searches observed peers and torrent participation with filters and pagination."),
            Map.entry("UserApi.publicProfile", "Reads the target profile according to visibility preferences and moderation state. Account fields hidden from the caller are omitted or masked."),
            Map.entry("UserApplicationApi.bypassIps", "Lists the approved bypass addresses for an application owned by the current user."),
            Map.entry("UserApplicationApi.create", "Creates a BTN application for the current user and returns its application credentials. Save the secret from the creation response."),
            Map.entry("UserApplicationApi.delete", "Deletes a BTN application owned by the caller."),
            Map.entry("UserApplicationApi.list", "Returns the caller's BTN applications with their current status and any recent bypass addresses."),
            Map.entry("UserApplicationApi.resetSecret", "Replaces the secret for a BTN application owned by the current user. Existing application clients must update their credential."),
            Map.entry("UserAvatar.proxyUserAvatar", "Returns or redirects to the avatar allowed by the target account's privacy settings. A cached blurred avatar supports conditional requests."),
            Map.entry("UserCareer.read", "Reads cumulative career totals and UTC daily contributions, subject to the target account's privacy preferences."),
            Map.entry("UserTrafficStatistics.daily", "Returns daily user traffic totals in UTC, newest first. Large byte values are decimal strings."),
            Map.entry("UserTrafficStatistics.network", "Returns UTC network traffic buckets the caller may view. Large byte values are decimal strings.")
    );
    private static final Map<String, String> PARAMETERS = Map.ofEntries(
            Map.entry("appId", "Public identifier of the BTN application."),
            Map.entry("banDays", "Rolling number of days used for the ban count ranking."),
            Map.entry("enabled", "Filter by current enabled state."),
            Map.entry("forceRoute", "Root URL selection: chinamainland for the optimized mainland URL, global for the global URL. Other values use automatic routing."),
            Map.entry("from", "Start of the requested date or time range."),
            Map.entry("githubUid", "Numeric ID assigned by GitHub, independent of the account login name."),
            Map.entry("id", "Identifier of the resource addressed by this operation."),
            Map.entry("ip", "IPv4 or IPv6 address in textual form."),
            Map.entry("keyword", "Search keyword. The fields searched depend on the resource."),
            Map.entry("language", "Requested response or export language."),
            Map.entry("limit", "Maximum number of results to return."),
            Map.entry("offset", "Number of results to skip."),
            Map.entry("page", "One-based page number."),
            Map.entry("provider", "Membership provider key. Provider keys are case-insensitive."),
            Map.entry("rev", "Ruleset revision previously received in X-BTN-ContentVersion."),
            Map.entry("scope", "Comment scope, as a single IPv4/IPv6 address or CIDR."),
            Map.entry("size", "Number of records requested per page. The endpoint may clamp or reject larger requests."),
            Map.entry("sort", "Field or ordering used to sort matching results."),
            Map.entry("to", "End of the requested date or time range."),
            Map.entry("uid", "Sparkle account identifier.")
    );

    private OpenApiOperationDetails() {
    }

    static Operation customize(Operation operation, HandlerMethod handler) {
        String controller = handler.getBeanType().getSimpleName().replaceFirst("Controller$", "");
        String methodName = handler.getMethod().getName();
        String key = controller + "." + methodName;
        String topic = TOPICS.getOrDefault(controller, words(controller.replaceFirst("^Admin", "")
                .replaceFirst("Api$", "")));
        operation.setTags(List.of(topic));
        if (operation.getSummary() == null || operation.getSummary().isBlank()) {
            operation.setSummary(SUMMARIES.getOrDefault(key, summary(topic, methodName)));
        }
        if (operation.getDescription() == null || operation.getDescription().isBlank()) {
            operation.setDescription(DESCRIPTIONS.getOrDefault(key, operation.getSummary() + "."));
        }
        if (operation.getParameters() != null) {
            operation.getParameters().forEach(parameter -> {
                if (parameter.getDescription() == null || parameter.getDescription().isBlank()) {
                    parameter.setDescription(PARAMETERS.getOrDefault(parameter.getName(), words(parameter.getName()) + "."));
                }
            });
        }
        for (Class<?> exception : handler.getMethod().getExceptionTypes()) {
            if (exception == UserApplicationNotFoundException.class || exception == UserNotFoundException.class) {
                OpenApiRouteDetails.addError(operation, "404", "The requested resource or application credential was not found.");
            } else if (exception == UserBannedException.class || exception == UserApplicationBannedException.class
                    || exception == AccessDeniedException.class) {
                OpenApiRouteDetails.addError(operation, "403", "The credentials do not authorize this operation, or the account or BTN application is suspended.");
            } else if (exception == PowCaptchaFailureException.class) {
                OpenApiRouteDetails.addError(operation, "403", "The proof-of-work challenge is missing, invalid, expired, or already used.");
            } else if (exception == RequestPageSizeTooLargeException.class) {
                OpenApiRouteDetails.addError(operation, "400", "The requested page size exceeds the configured maximum.");
            } else if (exception == TooManyUserApplicationException.class) {
                OpenApiRouteDetails.addError(operation, "507", "The account has reached its application limit.");
            }
        }
        return operation;
    }

    private static String summary(String topic, String methodName) {
        String subject = topic.length() > 1 && Character.isUpperCase(topic.charAt(1))
                ? topic : topic.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + topic.substring(1);
        return switch (methodName) {
            case "list" -> "List " + subject;
            case "get", "read" -> "Read " + subject;
            case "settings" -> "Read " + subject + " settings";
            case "status" -> "Read " + subject + " status";
            case "create" -> "Create " + subject + " entry";
            case "update", "save" -> "Update " + subject;
            case "updateSettings" -> "Update " + subject + " settings";
            case "delete" -> "Delete " + subject + " entry";
            case "sync" -> "Synchronize " + subject;
            case "refresh" -> "Refresh " + subject;
            case "options" -> "Read " + subject + " options";
            case "summary" -> "Read " + subject + " summary";
            case "detail" -> "Read " + subject + " entry";
            default -> words(methodName);
        };
    }

    private static String words(String identifier) {
        String phrase = WORD_BOUNDARY.matcher(identifier.replace('_', ' ').replace('-', ' ')).replaceAll(" ");
        if (phrase.isBlank()) {
            return phrase;
        }
        return Character.toUpperCase(phrase.charAt(0)) + phrase.substring(1);
    }
}
