package com.ghostchu.btn.sparkle.controller.ui.dto;

import com.ghostchu.btn.sparkle.service.GeoIpCatalogService;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public final class GeoIpOptionsModels {
    private GeoIpOptionsModels() {
    }

    @Schema(description = "Static and prefilled dropdown options for GeoIP filtering.")
    public record FilterOptionsResponse(
            @Schema(description = "Whether background indexing of all GeoIP MMDB catalogs has completed.")
            boolean ready,
            @Schema(description = "Available countries/regions from MaxMind GeoLite2.")
            List<GeoIpCatalogService.CountryOption> countries,
            @Schema(description = "Structured China administrative division tree (province -> city -> district).")
            List<GeoIpCatalogService.CnDivisionNode> cnDivisions,
            @Schema(description = "Prefilled ISP values indexed from GeoCN.")
            List<String> isps,
            @Schema(description = "Prefilled network type values indexed from GeoCN.")
            List<String> netTypes
    ) {
    }
}
