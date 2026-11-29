package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import io.swagger.v3.oas.annotations.media.Schema;

public final class VersionAlertModels {
    private VersionAlertModels() {
    }

    public record VersionAlertRule(
            @Schema(description = "Id.")
            String id,
            @Schema(description = "Name.")
            String name,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Product.")
            String product,
            @Schema(description = "Version Requirement.")
            String versionRequirement,
            @Schema(description = "Severity.")
            String severity,
            @Schema(description = "Subject.")
            String subject,
            @Schema(description = "Body.")
            String body,
            @Schema(description = "Once Per User.")
            boolean oncePerUser,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Updated By.")
            Long updatedBy
    ) {
    }

    public record VersionAlertRuleInput(
            @Schema(description = "Rule name, up to 255 characters after trimming.", requiredMode = Schema.RequiredMode.REQUIRED)
            String name,
            @Schema(description = "Whether the rule participates in automatic version checks.")
            boolean enabled,
            @Schema(description = "Client product name matched in User-Agent, up to 100 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String product,
            @Schema(description = "NPM-style semantic version requirement, up to 255 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String versionRequirement,
            @Schema(description = "INFO, WARNING, or SECURITY. Defaults to WARNING for an omitted or unrecognized value.")
            String severity,
            @Schema(description = "Non-blank email subject template, up to 500 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String subject,
            @Schema(description = "Non-blank email body template, up to 50000 characters.", requiredMode = Schema.RequiredMode.REQUIRED)
            String body,
            @Schema(description = "Whether an automatic alert is delivered at most once per account for this rule.")
            boolean oncePerUser
    ) {
    }

    public record VersionAlertMatch(
            @Schema(description = "Matched.")
            boolean matched,
            @Schema(description = "Product.")
            String product,
            @Schema(description = "Version.")
            String version,
            @Schema(description = "Version Requirement.")
            String versionRequirement,
            @Schema(description = "User Agent.")
            String userAgent
    ) {
    }

    public record VersionAlertDelivery(
            @Schema(description = "Id.")
            String id,
            @Schema(description = "Rule Id.")
            String ruleId,
            @Schema(description = "Rule Name.")
            String ruleName,
            @Schema(description = "User Id.")
            Long userId,
            @Schema(description = "Email.")
            String email,
            @Schema(description = "The account's display name, subject to applicable visibility rules.")
            String nickname,
            @Schema(description = "Product.")
            String product,
            @Schema(description = "Version.")
            String version,
            @Schema(description = "User Agent.")
            String userAgent,
            @Schema(description = "Status.")
            String status,
            @Schema(description = "Error.")
            String error,
            @Schema(description = "Trigger.")
            String trigger,
            @Schema(description = "Sent At as an ISO 8601 date-time.")
            OffsetDateTime sentAt
    ) {
    }
}
