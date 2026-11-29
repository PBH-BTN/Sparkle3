package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.HomepageIpFlagModels.DailyIpFlags;
import com.ghostchu.btn.sparkle.service.HomepageIpFlagService;
import com.ghostchu.btn.sparkle.service.HomepageStatisticsRefreshService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

@RestController
@Tag(name = "Homepage Ip Flag")
@RequiredArgsConstructor
public class HomepageIpFlagController {
    private final HomepageIpFlagService service;
    private final HomepageStatisticsRefreshService refreshService;

    @GetMapping("/api/ui/home/ip-flags")
    @Operation(summary = "Read daily IP flag statistics",
        description = "Returns the daily counts for IP flags over the requested inclusive UTC date range when enabled by the instance.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The inclusive UTC date range must cover at most 90 days and cannot end in the future.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The IP flag statistics feature is disabled.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public List<DailyIpFlags> daily(
            @Parameter(name = "from", in = ParameterIn.QUERY,
                description = "First day in the inclusive UTC range, formatted as YYYY-MM-DD.",
                required = true,
                schema = @Schema(type = "string", format = "date"))
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(name = "to", in = ParameterIn.QUERY,
                description = "Last day in the inclusive UTC range, formatted as YYYY-MM-DD.",
                required = true,
                schema = @Schema(type = "string", format = "date"))
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        if (!refreshService.isIpFlagsEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= 90
                || to.isAfter(LocalDate.now(ZoneOffset.UTC))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return service.daily(from, to);
    }
}
