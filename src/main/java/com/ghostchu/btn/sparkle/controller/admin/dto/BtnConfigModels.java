package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import io.swagger.v3.oas.annotations.media.Schema;

public final class BtnConfigModels {
    private BtnConfigModels() {
    }

    public record BtnConfigFieldView(
            @Schema(description = "Key.")
            String key,
            @Schema(description = "Section.")
            String section,
            @Schema(description = "Field.")
            String field,
            @Schema(description = "Value Type.")
            String valueType,
            @Schema(description = "Value.")
            String value,
            @Schema(description = "Default Value.")
            String defaultValue,
            @Schema(description = "Min.")
            Long min,
            @Schema(description = "Max.")
            Long max,
            @Schema(description = "Sensitive.")
            boolean sensitive,
            @Schema(description = "Value Configured.")
            boolean valueConfigured,
            @Schema(description = "Hot Reload.")
            boolean hotReload,
            @Schema(description = "Environment Override.")
            boolean environmentOverride,
            @Schema(description = "Source.")
            String source,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt
    ) {
    }

    public record BtnConfigView(
            @Schema(description = "Fields.")
            List<BtnConfigFieldView> fields,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt
    ) {
    }

    public record UpdateBtnConfigRequest(
            @Schema(description = "Settings keyed by the names returned by GET /api/admin/btn. Encode each value as a string in its declared format.")
            Map<String, String> values
    ) {
    }
}
