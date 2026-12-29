package com.ghostchu.btn.sparkle.service.signature;

import io.swagger.v3.oas.annotations.media.Schema;

public record SignatureVariableDefinition(
        @Schema(description = "Unique variable key.") String key,
        @Schema(description = "Category group.") SignatureVariableCategory category,
        @Schema(description = "Data type used for slot compatibility checks.") SignatureVariableType type,
        @Schema(description = "Privacy setting required to publicly display this value.") SignaturePrivacyRequirement privacyRequirement,
        @Schema(description = "Whether the value varies per visitor request.") boolean visitorDependent,
        @Schema(description = "Sample value used for template previews.") String sampleValue
) {
}
