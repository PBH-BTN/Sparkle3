package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.PointsModels.PointsLogPage;
import com.ghostchu.btn.sparkle.controller.ui.dto.PointsModels.PointsOverview;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.points.PointsQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Points")
@RequestMapping("/api/ui/points")
@RequiredArgsConstructor
public class PointsApiController {
    private final PointsQueryService pointsQueryService;

    @GetMapping("/overview")
    @Operation(summary = "Read your points balance",
        description = "Returns the caller's points balance and the per-module points summary. Large point values are represented as decimal strings.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public PointsOverview overview(
            @AuthenticationPrincipal SparkleUserDetails userDetails
    ) {
        return pointsQueryService.overview(userDetails.getUserId());
    }

    @GetMapping("/logs")
    @Operation(summary = "List your points transactions",
        description = "Returns the caller's paginated points ledger including the source and change in balance.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public PointsLogPage logs(
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number. Values below one are treated as one.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "1"))
            @RequestParam(defaultValue = "1") int page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The server restricts the effective size to 1–100.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal SparkleUserDetails userDetails
    ) {
        return pointsQueryService.logs(userDetails.getUserId(), page, size);
    }
}
