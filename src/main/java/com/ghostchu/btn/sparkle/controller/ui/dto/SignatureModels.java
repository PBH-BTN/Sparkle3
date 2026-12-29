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
            String code,
            String name,
            String description,
            int width,
            int height,
            double scaleFactor,
            String outputFormat,
            List<SignatureSlotSchema> slots
    ) {
    }

    public record PrivacyStateView(
            String avatarVisibility,
            String usernameVisibility,
            String pointsVisibility,
            String lifetimeTrafficVisibility,
            boolean nicknameApproved,
            boolean avatarApproved
    ) {
    }

    public record SignatureCatalogResponse(
            SignatureGlobalMode globalMode,
            int maxCardsPerUser,
            int cacheTtlSeconds,
            List<SignatureTemplateSummary> templates,
            List<SignatureVariableDefinition> variables,
            PrivacyStateView privacy
    ) {
    }

    public record SignatureCardView(
            String id,
            String publicToken,
            String templateId,
            String templateCode,
            String templateName,
            String title,
            Map<String, String> slotBindings,
            boolean enabled,
            @Schema(description = "View count for this card as a decimal string.") String viewCount,
            @Schema(description = "Click count for this card as a decimal string.") String clickCount,
            boolean usesVisitorVariables,
            List<SignaturePrivacyWarning> privacyWarnings,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
    }

    public record SignatureCardListResponse(
            List<SignatureCardView> cards,
            @Schema(description = "Aggregated view count across all user cards as a decimal string.") String totalViews,
            @Schema(description = "Aggregated click count across all user cards as a decimal string.") String totalClicks,
            int maxCardsPerUser
    ) {
    }

    public record SignatureCardRequest(
            @Schema(description = "Template identifier as a decimal string.") String templateId,
            String title,
            Map<String, String> slotBindings,
            Boolean enabled
    ) {
    }

    public record SignaturePreviewRequest(
            @Schema(description = "Optional existing card ID for live stat counts.") String cardId,
            String templateId,
            Map<String, String> slotBindings
    ) {
    }

    public record SignaturePreviewResponse(
            String dataUri,
            List<SignaturePrivacyWarning> privacyWarnings
    ) {
    }

    public record EmbedCodesView(
            String imageUrl,
            String clickUrl,
            String bbcode,
            String html,
            String markdown,
            String img
    ) {
    }
}
