package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.GeoIpOptionsModels;
import com.ghostchu.btn.sparkle.service.GeoIpCatalogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = "GeoIP options")
@RequestMapping("/api/ui/geoip")
@RequiredArgsConstructor
public class GeoIpOptionsController {
    private final GeoIpCatalogService catalogService;

    @GetMapping("/options")
    @Operation(
            summary = "Get GeoIP filter dropdown options",
            description = "Returns countries, the China administrative division tree, and prefilled ISP/netType options indexed from GeoLite2 and GeoCN."
    )
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    public GeoIpOptionsModels.FilterOptionsResponse options() {
        return new GeoIpOptionsModels.FilterOptionsResponse(
                catalogService.isReady(),
                catalogService.getCountries(),
                catalogService.getCnDivisionTree(),
                catalogService.getPrefilledIsps(),
                catalogService.getPrefilledNetTypes()
        );
    }

    @GetMapping("/asns")
    @Operation(
            summary = "Search ASN options",
            description = "Searches autonomous system numbers and organization names indexed from MaxMind GeoLite2-ASN, ordered by network coverage."
    )
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    public List<GeoIpCatalogService.AsnOption> searchAsns(
            @Parameter(description = "Optional ASN number (with or without AS prefix) or organization substring.")
            @RequestParam(required = false) String q,
            @Parameter(description = "Zero-based pagination offset.")
            @RequestParam(defaultValue = "0") int offset,
            @Parameter(description = "Maximum number of results (1-500).")
            @RequestParam(defaultValue = "200") int limit
    ) {
        return catalogService.searchAsns(q, offset, limit);
    }

    @GetMapping("/cities")
    @Operation(
            summary = "Search non-CN city options",
            description = "Searches MaxMind GeoLite2 city entries by optional ISO country code and name/ID query."
    )
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    public List<GeoIpCatalogService.WorldCityOption> searchCities(
            @Parameter(description = "Optional two-letter ISO country code.")
            @RequestParam(required = false) String country,
            @Parameter(description = "Optional city name substring or GeoName ID prefix.")
            @RequestParam(required = false) String q,
            @Parameter(description = "Maximum number of results (1-100).")
            @RequestParam(defaultValue = "50") int limit
    ) {
        return catalogService.searchWorldCities(country, q, limit);
    }

    @GetMapping("/isps")
    @Operation(
            summary = "Search ISP options",
            description = "Searches ISP names indexed from GeoCN and MaxMind GeoLite2-ASN."
    )
    @ApiResponse(responseCode = "200", description = "OK", useReturnTypeSchema = true)
    public List<String> searchIsps(
            @Parameter(description = "Optional ISP substring.")
            @RequestParam(required = false) String q,
            @Parameter(description = "Maximum number of results (1-100).")
            @RequestParam(defaultValue = "50") int limit
    ) {
        return catalogService.searchIsps(q, limit);
    }
}
