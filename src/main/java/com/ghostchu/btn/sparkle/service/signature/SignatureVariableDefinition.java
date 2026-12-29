package com.ghostchu.btn.sparkle.service.signature;

import com.ghostchu.btn.sparkle.service.renderer.ExternalRenderCachePolicy;
import io.swagger.v3.oas.annotations.media.Schema;

public record SignatureVariableDefinition(
        @Schema(description = "Unique variable key.") String key,
        @Schema(description = "Category group.") SignatureVariableCategory category,
        @Schema(description = "Data type used for slot compatibility checks.") SignatureVariableType type,
        @Schema(description = "Privacy setting required to publicly display this value.") SignaturePrivacyRequirement privacyRequirement,
        @Schema(description = "Whether the value varies per visitor request.") boolean visitorDependent,
        @Schema(description = "Whether responses containing this variable may be cached by shared CDNs or proxies.") boolean allowCdnCache,
        @Schema(description = "Whether responses containing this variable may be cached by end-user browsers.") boolean allowBrowserCache,
        @Schema(description = "Sample value used for template previews.") String sampleValue
) implements ExternalRenderCachePolicy {
}
