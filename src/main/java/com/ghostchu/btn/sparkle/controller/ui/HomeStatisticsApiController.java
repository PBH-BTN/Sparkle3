package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.HomeStatisticsModels.HomeCompanionStatisticsResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.HomeStatisticsModels.HomeNetworkStatisticsResponse;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.HomeStatisticsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Homepage statistics")
@RequestMapping("/api/ui/statistics")
@RequiredArgsConstructor
public class HomeStatisticsApiController {
    private final HomeStatisticsService statisticsService;

    @GetMapping("/home")
    @Operation(summary = "Read enabled homepage charts",
        description = "Returns the enabled homepage network statistics for the selected data source and rolling time window.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The window or data source is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public HomeNetworkStatisticsResponse home(
            @Parameter(name = "days", in = ParameterIn.QUERY,
                description = "Length of the statistics window in days.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "7", allowableValues = {"1", "7", "14", "30"}))
            @RequestParam(defaultValue = "7") int days,
            @Parameter(name = "source", in = ParameterIn.QUERY,
                description = "Data source. Use ban for ban observations or all for all peer observations.",
                schema = @Schema(type = "string", defaultValue = "ban"))
            @RequestParam(defaultValue = "ban") String source
    ) throws BusinessException {
        return statisticsService.getNetworkStatistics(days, source);
    }

    @GetMapping("/companion")
    @Operation(summary = "Read companion statistics",
        description = "Returns enabled BTN client statistics, including versions and address stack distributions.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public HomeCompanionStatisticsResponse companion() {
        return statisticsService.getCompanionStatistics();
    }
}
