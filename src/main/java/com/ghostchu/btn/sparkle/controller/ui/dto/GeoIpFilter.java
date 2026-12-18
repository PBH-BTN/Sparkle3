package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "All supplied fields must match. Text uses case-insensitive literal substring matching unless marked exact. N/A selects missing values.",
        additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record GeoIpFilter(
        @Schema(description = "Two-letter country code, case-insensitive exact match.") String countryIso,
        @Schema(description = "Exact numeric city or China administrative division identifier. For China divisions, selecting a province or prefecture matches all descendant divisions.") String cityIso,
        @Schema(description = "Exact autonomous system number, with an optional AS prefix.") String asNumber,
        @Schema(description = "Internet service provider.") String isp,
        @Schema(description = "Network classification.") String netType
) {
    @JsonAnySetter
    public void rejectUnknownField(String field, Object value) {
        throw new IllegalArgumentException("Unknown GeoIP filter");
    }
}
