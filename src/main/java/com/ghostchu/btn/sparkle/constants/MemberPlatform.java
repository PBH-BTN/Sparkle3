package com.ghostchu.btn.sparkle.constants;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Arrays;
import java.util.Optional;

@Schema(description = "Sparkle membership platform key.", enumAsRef = true)
public enum MemberPlatform {
    @Schema(description = "Afdian orders and donations imported using the configured application credentials.")
    AFDIAN,
    @Schema(description = "Patreon memberships synchronized through OAuth and Patreon webhooks.")
    PATREON,
    @Schema(description = "Ko-fi payments received through the verified Ko-fi webhook.")
    KOFI,
    @Schema(description = "面包多 membership records.")
    MIANBAODUO,
    @Schema(description = "联动 membership records.")
    LIANDONG;

    public static Optional<MemberPlatform> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        return Arrays.stream(values())
                .filter(platform -> platform.name().equalsIgnoreCase(value.trim()))
                .findFirst();
    }
}
