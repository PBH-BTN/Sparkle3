package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.TrafficStatisticsModels.TrafficPage;
import com.ghostchu.btn.sparkle.controller.ui.dto.TrafficStatisticsModels.DailyTraffic;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AdminConfigService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserTrafficStatisticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@Tag(name = "Network and personal traffic")
@RequiredArgsConstructor
@RequestMapping("/api/ui/user/traffic")
public class UserTrafficStatisticsController {
    private final UserTrafficStatisticsService service;
    private final AdminConfigService config;
    private final IUserService users;

    @GetMapping
    @Operation(summary = "List your daily traffic statistics",
        description = "Returns daily user traffic totals in UTC, newest first. Large byte values are decimal strings.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Page must be at least 1 and size must be between 1 and 100.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public TrafficPage daily(
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.",
                schema = @Schema(type = "integer", format = "int64", minimum = "1", defaultValue = "1"))
            @RequestParam(defaultValue="1") long page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Number of records requested per page. The endpoint may clamp or reject larger requests.",
                schema = @Schema(type = "integer", format = "int32", minimum = "1", maximum = "100", defaultValue = "30"))
            @RequestParam(defaultValue="30") int size,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return service.daily(principal.getUserId(),page,size);
    }

    @GetMapping("/network")
    @Operation(summary = "Read network-wide traffic for a date range",
        description = "Returns UTC network traffic buckets the caller may view. Large byte values are decimal strings.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Unsupported number of days.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "This account cannot access the requested network statistics.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public List<DailyTraffic> network(
            @Parameter(name = "days", in = ParameterIn.QUERY,
                description = "Number of UTC calendar-day buckets in the requested window.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "30", allowableValues = {"7", "14", "30"}))
            @RequestParam(required = false) Integer days,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var access = config.homepageTrafficAccess(users.getById(principal.getUserId()));
        if (!access.traffic() && !access.totalLoss()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return days == null ? service.network(access) : service.network(access, days);
    }
}
