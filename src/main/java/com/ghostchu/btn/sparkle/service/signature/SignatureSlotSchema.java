package com.ghostchu.btn.sparkle.service.signature;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record SignatureSlotSchema(
        @Schema(description = "Unique slot identifier within the template.") String slotKey,
        @Schema(description = "Human-readable slot name.") String label,
        @Schema(description = "Optional slot description.") String description,
        @Schema(description = "Variable types accepted by this slot.") List<SignatureVariableType> allowedTypes,
        @Schema(description = "Whether a variable must be bound to this slot.") boolean required,
        @Schema(description = "Default variable key when creating a new card.") String defaultVariable,
        @Schema(description = "Normalized canvas coordinates for drag-and-drop editing.") SignatureSlotLayout layout
) {
}
