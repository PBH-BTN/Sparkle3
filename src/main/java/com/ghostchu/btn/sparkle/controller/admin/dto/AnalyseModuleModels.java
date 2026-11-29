package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.util.List;
import java.util.Map;
import io.swagger.v3.oas.annotations.media.Schema;

public final class AnalyseModuleModels {
    private AnalyseModuleModels() {
    }

    public record ModuleFieldView(
            @Schema(description = "Field.")
            String field,
            @Schema(description = "Key.")
            String key,
            @Schema(description = "Type.")
            String type,
            @Schema(description = "Value.")
            String value,
            @Schema(description = "Restart Required.")
            boolean restartRequired
    ) {
    }

    public record ModuleView(
            @Schema(description = "Id.")
            String id,
            @Schema(description = "Enabled.")
            boolean enabled,
            @Schema(description = "Fields.")
            List<ModuleFieldView> fields
    ) {
    }

    public record UpdateModuleRequest(
            @Schema(description = "Settings keyed by the module field names from the module listing. Encode each value using the documented field type.")
            Map<String, String> values
    ) {
    }

    public record RunModuleResponse(
            @Schema(description = "Module.")
            String module,
            @Schema(description = "Started.")
            boolean started
    ) {
    }
}
