package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "All supplied fields must match. Text uses case-insensitive literal substring matching unless marked exact. N/A selects missing values.",
        additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record GeoIpFilter(
        @Schema(description = "Two-letter country code, case-insensitive exact match.") String countryIso,
        @Schema(description = "Country name.") String countryName,
        @Schema(description = "Exact numeric city identifier.") String cityIso,
        @Schema(description = "City name.") String cityName,
        @Schema(description = "Province or region.") String cnProvince,
        @Schema(description = "Local city name.") String cnCity,
        @Schema(description = "District name.") String cnDistricts,
        @Schema(description = "Exact autonomous system number, with an optional AS prefix.") String asNumber,
        @Schema(description = "Autonomous system organization.") String asOrganization,
        @Schema(description = "Exact IP address reported by the autonomous system lookup.") String asIpAddress,
        @Schema(description = "Exact network address reported by the autonomous system lookup.") String asNetworkAddress,
        @Schema(description = "Exact network prefix length from 0 to 128.") String asNetworkPrefixLength,
        @Schema(description = "Internet service provider.") String isp,
        @Schema(description = "Network classification.") String netType
) {
    @JsonAnySetter
    public void rejectUnknownField(String field, Object value) {
        throw new IllegalArgumentException("Unknown GeoIP filter");
    }
}
