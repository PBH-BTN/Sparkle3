package com.ghostchu.btn.sparkle.openapi;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.StringSchema;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.addError;
import static com.ghostchu.btn.sparkle.openapi.OpenApiRouteDetails.header;

@Configuration(proxyBeanMethods = false)
class OpenApiUiDetails {
    private static final Map<String, String> DESCRIPTIONS = Map.ofEntries(
            Map.entry("AfdianApiController.binding", "Returns configuration readiness and binding status, including the linked Afdian identity and donation information when the caller has a binding."),
            Map.entry("AfdianApiController.bind", "Links the sponsor account from a completed Afdian order to the caller. The order number must contain 4–128 ASCII letters, digits, underscores or hyphens after trimming."),
            Map.entry("AfdianApiController.unbind", "Removes the caller's Afdian membership binding. Previously issued licenses remain stored."),
            Map.entry("AnnouncementApiController.list", "Lists the currently effective public notices for GLOBAL_TOP or HOME_HERO, with bilingual content and a flag indicating whether the browser may dismiss each notice."),
            Map.entry("BanHistoryApiController.getFilterOptions", "Returns distinct non-null ban module names in ascending order. Use a returned value as the exact moduleName filter in POST /api/banhistory/query."),
            Map.entry("BanHistoryApiController.queryBanHistory", "Searches bans over the selected inclusive period, defaulting to the last seven days. The maximum range is three calendar months. The response includes the actual date bounds in appliedFilters. Without explicit filters, records are returned and total and pages are zero because the server skips counting."),
            Map.entry("ClientDiscoveryApiController.getFilterOptions", "Returns distinct non-null client classifications in ascending order. Use a returned value as the exact clientType filter in POST /api/clientdiscovery/query."),
            Map.entry("ClientDiscoveryApiController.queryClientDiscovery", "Searches submitter-observed BitTorrent client signatures by peer ID, client name, version and exact classification. Results default to newest observation first, with a maximum effective page size of 100."),
            Map.entry("CommunityGroupController.list", "Lists enabled community groups and their available public links or GitHub membership options for the account."),
            Map.entry("CommunityGroupController.githubStatus", "Returns organization and team membership states for the linked GitHub account. A successful HTTP response may report NOT_LINKED, UNAVAILABLE or ERROR when membership cannot be read."),
            Map.entry("CommunityGroupController.join", "Requests a GitHub invitation for the linked account and the group's configured teams. An active or pending membership is returned without sending another invitation."),
            Map.entry("FeatureAvailabilityController.features", "Indicates which integrations are configured and which community features can be offered in account settings."),
            Map.entry("FooterApiController.footer", "Returns the footer links, service metrics, time and visitor data visible to the caller. Support buttons are visible to all visitors. The response varies by authentication."),
            Map.entry("InboxApiController.list", "Lists the caller's inbox, including grouped direct-message conversations. The unreadOnly filter narrows the results to unread entries, with page size limited to 100."),
            Map.entry("InboxApiController.conversation", "Lists messages in the direct conversation containing the selected inbox entry, restricted to the caller's copy and participants. Each page contains at most 100 messages."),
            Map.entry("InboxApiController.unreadCount", "Returns the number of unread messages in the caller's inbox."),
            Map.entry("InboxApiController.markRead", "Marks the addressed message as read for the current recipient. A missing or already read message leaves the inbox unchanged."),
            Map.entry("InboxApiController.markAllRead", "Marks the current recipient's unread messages as read."),
            Map.entry("InboxApiController.delete", "Removes the addressed message from the caller's inbox. A missing or already deleted message leaves the inbox unchanged."),
            Map.entry("NotificationPreferenceApiController.get", "Lists all effective notification preferences. Legal and account security delivery is mandatory. Data export notifications require inbox delivery. Each category reports the current inbox and email settings and whether the preference is locked."),
            Map.entry("NotificationPreferenceApiController.update", "Updates the supplied categories and returns all effective preferences. Category keys are case-insensitive. Omitted channel values retain their existing settings. Mandatory channels remain enabled."),
            Map.entry("PointsApiController.overview", "Returns the caller's points balance and the per-module points summary. Large point values are represented as decimal strings."),
            Map.entry("PointsApiController.logs", "Returns the caller's paginated points ledger including the source and change in balance."),
            Map.entry("RankingApiController.ranking", "Returns up to 500 ranked traffic contributors, with a separate entry for the caller when available. Name and avatar visibility are applied to ranked entries."),
            Map.entry("RankingApiController.pointsRanking", "Returns up to 500 non-system accounts ordered by points descending and account ID ascending. Display names and avatars respect profile visibility. The separate self entry is included when the caller publishes their points."),
            Map.entry("RulePreviewController.preview", "Returns the current BTN IP rule preview and summary counts as published by the server."),
            Map.entry("SwarmTrackerApiController.querySwarmTracker", "Searches reported observations by torrent, peer, traffic, progress and time filters. An unknown info hash yields an empty page. Without explicit filters the server skips counting, so total and pages are zero even when records are returned."),
            Map.entry("UserApiController.profile", "Returns the caller's own account and privacy settings, linked account metadata, points and lifetime traffic."),
            Map.entry("UserApiController.privacy", "Returns the account's effective visibility settings for avatar, nickname, points and lifetime traffic."),
            Map.entry("UserApiController.updatePrivacy", "Updates the caller's visibility settings. Avatar, nickname and points visibility are required. Omitting lifetime traffic visibility preserves its current value."),
            Map.entry("UserApiController.sendContactEmail", "Sends a plain-text contact email when recipient and instance policies allow it. The subject and text limits are 80 and 2000 characters respectively. The response reports remaining sends out of 15 per day."),
            Map.entry("UserApiController.sendMessage", "Sends a direct inbox message when recipient policy allows it. The subject and content limits are 500 and 20000 characters respectively. The response reports remaining sends out of 15 per day."),
            Map.entry("UserApplicationApiController.list", "Lists the caller's BTN applications, newest first. Active bypass-enabled applications include distinct IP addresses seen in the past hour. Credentials are supplied on creation and secret reset."),
            Map.entry("UserCareerController.read", "Returns lifetime traffic and contribution metrics for the selected account. The result is empty when viewing another account whose lifetime traffic is private."));

    @Bean
    OperationCustomizer sparkleUserDocumentation() {
        return (operation, handler) -> {
            String key = handler.getBeanType().getSimpleName() + "." + handler.getMethod().getName();
            String description = DESCRIPTIONS.get(key);
            if (description != null) {
                operation.setDescription(description);
                describeResponses(key, operation);
            }
            return operation;
        };
    }

    private void describeResponses(String key, Operation operation) {
        switch (key) {
            case "CommunityGroupController.join" -> {
                addError(operation, "400", "The group does not support GitHub invitations or the linked GitHub profile is missing or invalid.");
                addError(operation, "404", "The requested group is unavailable.");
                addError(operation, "503", "The GitHub community integration is not configured.");
            }
            case "FooterApiController.footer" -> operation.getResponses().get("200")
                    .addHeaderObject("Vary", header("The footer visibility depends on Cookie and Authorization.", new StringSchema()))
                    .addHeaderObject("Cache-Control", header("Prevents caching account-specific footer data.", new StringSchema().example("no-store")));
            case "InboxApiController.conversation" -> addError(operation, "404", "The selected message is not in an accessible direct conversation.");
            case "RankingApiController.ranking" -> addError(operation, "404", "The instance has disabled swarm statistics.");
            case "UserApiController.profile", "UserApiController.privacy", "UserApiController.updatePrivacy",
                 "UserCareerController.read" -> addError(operation, "404", "The requested account no longer exists.");
            case "UserApiController.sendContactEmail", "UserApiController.sendMessage" -> {
                addError(operation, "404", "The selected recipient could not be found.");
                addError(operation, "429", "The sender has reached the daily limit.");
                if ("UserApiController.sendContactEmail".equals(key)) {
                    addError(operation, "502", "The mail service could not deliver the message.");
                }
            }
            default -> {
                // Other user operations use their typed responses and common authentication errors.
            }
        }
    }
}
