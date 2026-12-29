package com.ghostchu.btn.sparkle.service.signature;

import io.swagger.v3.oas.annotations.media.Schema;

public record SignaturePrivacyWarning(
        @Schema(description = "Affected slot identifier.") String slotKey,
        @Schema(description = "Bound variable key.") String variableKey,
        @Schema(description = "Privacy requirement that is not fully open.") SignaturePrivacyRequirement requirement,
        @Schema(description = "Machine-readable warning code.") String reasonCode
) {
}
