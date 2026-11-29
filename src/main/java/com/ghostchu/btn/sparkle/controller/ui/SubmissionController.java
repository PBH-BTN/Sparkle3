package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.SubmissionModels.SubmissionPage;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.SubmissionService;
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

@RestController
@Tag(name = "Submission")
@RequestMapping("/api/ui/submissions")
@RequiredArgsConstructor
public class SubmissionController {
    private final SubmissionService service;

    @GetMapping
    @Operation(summary = "List recent submissions for owned BTN applications",
        description = "Returns recent reports associated with the caller's BTN applications. Select a dataset and a supported rolling window.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The submission type, date window, or pagination is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public SubmissionPage query(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(name = "type", in = ParameterIn.QUERY,
                description = "Choose the owned-application ban, client-discovery or swarm dataset.",
                schema = @Schema(type = "string", defaultValue = "bans", allowableValues = {"bans", "clients", "swarm"}))
            @RequestParam(defaultValue = "bans") String type,
            @Parameter(name = "days", in = ParameterIn.QUERY,
                description = "Number of days of recent submissions to include.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "3", allowableValues = {"1", "3", "7"}))
            @RequestParam(defaultValue = "3") int days,
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.",
                schema = @Schema(type = "integer", format = "int32", minimum = "1", defaultValue = "1"))
            @RequestParam(defaultValue = "1") int page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Number of records requested per page. Values outside the allowed range are rejected.",
                schema = @Schema(type = "integer", format = "int32", minimum = "1", maximum = "100", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size
    ) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var result = service.query(principal.getUserId(), type, days, page, size);
        return new SubmissionPage(result.getRecords(), result.getCurrent(), result.getSize(),
                result.getTotal(), result.getPages());
    }
}
