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
            Map.entry("AnnouncementApiController.list", "Lists the currently effective public notices for GLOBAL_TOP or HOME_HERO, with bilingual content and a flag indicating whether the browser may dismiss each notice."),
            Map.entry("CommunityGroupController.list", "Lists enabled community groups and their available public links or GitHub membership options for the account."),
            Map.entry("CommunityGroupController.githubStatus", "Returns the linked GitHub account's organization and team membership states for the chosen group. Inability to read membership may appear as a status in a successful response."),
            Map.entry("CommunityGroupController.join", "Requests a GitHub invitation for the linked account and the group's configured teams. An active or pending membership is returned without sending another invitation."),
            Map.entry("FeatureAvailabilityController.features", "Indicates which integrations are configured and which community features can be offered in account settings."),
            Map.entry("FooterApiController.footer", "Returns the footer links, service metrics, time and visitor data visible to the caller. Support buttons are visible to all visitors. The response varies by authentication."),
            Map.entry("InboxApiController.list", "Lists the caller's inbox and direct-message conversations, optionally limited to unread items."),
            Map.entry("InboxApiController.conversation", "Lists messages in the conversation containing the selected message, restricted to the caller's copy and participants."),
            Map.entry("InboxApiController.unreadCount", "Returns the number of unread messages in the caller's inbox."),
            Map.entry("InboxApiController.markRead", "Marks the addressed message as read for the current recipient. A missing or already read message leaves the inbox unchanged."),
            Map.entry("InboxApiController.markAllRead", "Marks the current recipient's unread messages as read."),
            Map.entry("InboxApiController.delete", "Removes the addressed message from the caller's inbox. A missing or already deleted message leaves the inbox unchanged."),
            Map.entry("NotificationPreferenceApiController.get", "Lists notification categories, enabled inbox and email channels, and whether each preference is locked."),
            Map.entry("NotificationPreferenceApiController.update", "Updates the supplied categories and returns the complete effective preferences. Locked categories retain mandatory delivery, and omitted channel values retain their existing settings."),
            Map.entry("PointsApiController.overview", "Returns the caller's points balance and the per-module points summary. Large point values are represented as decimal strings."),
            Map.entry("PointsApiController.logs", "Returns the caller's paginated points ledger including the source and change in balance."),
            Map.entry("RankingApiController.ranking", "Returns up to 500 ranked traffic contributors, with a separate entry for the caller when available. Name and avatar visibility are applied to ranked entries."),
            Map.entry("RankingApiController.pointsRanking", "Returns up to 500 non-system accounts ordered by points and account ID. Hidden points are masked, and callers appear separately only when they publish their points."),
            Map.entry("RulePreviewController.preview", "Returns the current BTN IP rule preview and summary counts as published by the server."),
            Map.entry("UserApiController.profile", "Returns the caller's own account and privacy settings, linked account metadata, points and lifetime traffic."),
            Map.entry("UserApiController.privacy", "Returns the account's effective visibility settings for avatar, nickname, points and lifetime traffic."),
            Map.entry("UserApiController.updatePrivacy", "Updates the caller's visibility settings. Avatar, nickname and points visibility are required. Omitting lifetime traffic visibility preserves its current value."),
            Map.entry("UserApiController.sendContactEmail", "Sends a plain-text contact email to the selected user when recipient and instance policies allow it. A successful response includes the sender's remaining daily quota."),
            Map.entry("UserApiController.sendMessage", "Sends a direct inbox message to the selected user when recipient policies allow it. A successful response includes the sender's remaining daily quota."),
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
