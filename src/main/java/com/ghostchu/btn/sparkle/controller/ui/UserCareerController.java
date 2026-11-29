package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.UserCareerService;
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
@Tag(name = "User career statistics")
@RequiredArgsConstructor
@RequestMapping("/api/ui/user/career")
public class UserCareerController {
    private final UserCareerService service;

    @GetMapping("/{uid}")
    @Operation(summary = "Read user career statistics",
        description = "Returns lifetime traffic and contribution metrics for the selected account. The result is empty when viewing another account whose lifetime traffic is private.")
    @ApiResponse(responseCode = "200", description = "Career metrics for the requested user. The 200 response is empty when privacy settings hide the data from the caller.",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "The requested account no longer exists.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public UserCareerService.CareerView read(
            @Parameter(name = "uid", in = ParameterIn.PATH,
                description = "Sparkle account identifier.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long uid,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return service.read(principal.getUserId(), uid);
    }
}
