package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.PeerInsightsModels.BanPeerInsightsResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.PeerInsightsModels.SwarmPeerInsightsResponse;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.PeerInsightsService;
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
@Tag(name = "Peer insights")
@RequestMapping("/api/ui/peer-insights")
@RequiredArgsConstructor
public class PeerInsightsApiController {
    private final PeerInsightsService peerInsightsService;

    @GetMapping("/swarm")
    @Operation(summary = "Read aggregate peer swarm insights",
        description = "Returns aggregate swarm observation statistics for the selected number of days.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The selected reporting window is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public SwarmPeerInsightsResponse swarm(
            @Parameter(name = "days", in = ParameterIn.QUERY,
                description = "Maximum age of observations, in days.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "7", allowableValues = {"1", "3", "7"}))
            @RequestParam(defaultValue = "7") int days
    ) throws BusinessException {
        return peerInsightsService.swarmInsights(days);
    }

    @GetMapping("/ban")
    @Operation(summary = "Read aggregate peer ban insights",
        description = "Returns aggregate statistics for peers reported in bans for the selected number of days.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The selected reporting window is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public BanPeerInsightsResponse ban(
            @Parameter(name = "days", in = ParameterIn.QUERY,
                description = "Maximum age of observations, in days.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "7", allowableValues = {"1", "3", "7"}))
            @RequestParam(defaultValue = "7") int days
    ) throws BusinessException {
        return peerInsightsService.banInsights(days);
    }
}
