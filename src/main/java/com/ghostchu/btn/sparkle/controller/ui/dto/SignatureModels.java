package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.ghostchu.btn.sparkle.service.signature.SignatureGlobalMode;
import com.ghostchu.btn.sparkle.service.signature.SignaturePrivacyWarning;
import com.ghostchu.btn.sparkle.service.signature.SignatureSlotSchema;
import com.ghostchu.btn.sparkle.service.signature.SignatureVariableDefinition;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public final class SignatureModels {
    private SignatureModels() {
    }

    public record SignatureTemplateSummary(
            @Schema(description = "Template identifier as a decimal string.") String id,
            @Schema(description = "Unique template code.") String code,
            @Schema(description = "Display name of the template.") String name,
            @Schema(description = "Description of the template.") String description,
            @Schema(description = "Rendered viewport width in pixels.") int width,
            @Schema(description = "Rendered viewport height in pixels.") int height,
            @Schema(description = "Device pixel scale factor.") double scaleFactor,
            @Schema(description = "Output image format (webp or png).") String outputFormat,
            @Schema(description = "Slot definitions and drag-and-drop canvas coordinates.") List<SignatureSlotSchema> slots
    ) {
    }

    public record PrivacyStateView(
            @Schema(description = "Current avatar visibility setting.") String avatarVisibility,
            @Schema(description = "Current username visibility setting.") String usernameVisibility,
            @Schema(description = "Current Bytes points visibility setting.") String pointsVisibility,
            @Schema(description = "Current lifetime career traffic visibility setting.") String lifetimeTrafficVisibility,
            @Schema(description = "Whether the account nickname has passed moderation.") boolean nicknameApproved,
            @Schema(description = "Whether the account avatar has passed moderation.") boolean avatarApproved
    ) {
    }

    public record SignatureCatalogResponse(
            @Schema(description = "Current global signature card serving mode.") SignatureGlobalMode globalMode,
            @Schema(description = "Maximum number of signature cards allowed per user.") int maxCardsPerUser,
            @Schema(description = "Configured image cache TTL in seconds.") int cacheTtlSeconds,
            @Schema(description = "Enabled templates available for selection.") List<SignatureTemplateSummary> templates,
            @Schema(description = "Variable definitions supported in template slots.") List<SignatureVariableDefinition> variables,
            @Schema(description = "Signed-in user's current privacy and moderation state.") PrivacyStateView privacy
    ) {
    }

    public record SignatureCardView(
            @Schema(description = "Card identifier as a decimal string.") String id,
            @Schema(description = "Public URL token used to fetch the signature image and redirect link.") String publicToken,
            @Schema(description = "Template identifier as a decimal string.") String templateId,
            @Schema(description = "Code of the assigned template.") String templateCode,
            @Schema(description = "Display name of the assigned template.") String templateName,
            @Schema(description = "User-assigned title for the signature card.") String title,
            @Schema(description = "Mapping of template slot keys to bound variable keys.") Map<String, String> slotBindings,
            @Schema(description = "Whether the signature card is enabled for public rendering.") boolean enabled,
            @Schema(description = "View count for this card as a decimal string.") String viewCount,
            @Schema(description = "Click count for this card as a decimal string.") String clickCount,
            @Schema(description = "Whether any bound variable depends on the visitor's request context.") boolean usesVisitorVariables,
            @Schema(description = "Privacy or moderation warnings affecting bound variables.") List<SignaturePrivacyWarning> privacyWarnings,
            @Schema(description = "Creation timestamp of the signature card.") OffsetDateTime createdAt,
            @Schema(description = "Last modification timestamp of the signature card.") OffsetDateTime updatedAt
    ) {
    }

    public record SignatureCardListResponse(
            @Schema(description = "Signature cards owned by the signed-in user.") List<SignatureCardView> cards,
            @Schema(description = "Aggregated view count across all user cards as a decimal string.") String totalViews,
            @Schema(description = "Aggregated click count across all user cards as a decimal string.") String totalClicks,
            @Schema(description = "Maximum number of signature cards allowed per user.") int maxCardsPerUser
    ) {
    }

    public record SignatureCardRequest(
            @Schema(description = "Template identifier as a decimal string.") String templateId,
            @Schema(description = "User-assigned title for the signature card.") String title,
            @Schema(description = "Mapping of template slot keys to bound variable keys.") Map<String, String> slotBindings,
            @Schema(description = "Whether the signature card is enabled for public rendering.") Boolean enabled
    ) {
    }

    public record SignaturePreviewRequest(
            @Schema(description = "Optional existing card ID for live stat counts.") String cardId,
            @Schema(description = "Template identifier as a decimal string.") String templateId,
            @Schema(description = "Draft mapping of template slot keys to bound variable keys.") Map<String, String> slotBindings
    ) {
    }

    public record SignaturePreviewResponse(
            @Schema(description = "Rendered preview image encoded as a base64 data URI.") String dataUri,
            @Schema(description = "Privacy or moderation warnings detected for the draft bindings.") List<SignaturePrivacyWarning> privacyWarnings
    ) {
    }

    public record EmbedCodesView(
            @Schema(description = "Direct signature image URL.") String imageUrl,
            @Schema(description = "Click-tracking URL that redirects to the owner profile.") String clickUrl,
            @Schema(description = "BBCode snippet wrapping the image in the tracking link.") String bbcode,
            @Schema(description = "HTML anchor and image snippet.") String html,
            @Schema(description = "Markdown linked image snippet.") String markdown,
            @Schema(description = "Direct image URL for plain image embedding.") String img
    ) {
    }
}
