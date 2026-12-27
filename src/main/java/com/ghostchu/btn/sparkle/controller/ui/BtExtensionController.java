package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.BtExtensionModels.Trend;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.BtExtensionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class BtExtensionController {
    private final BtExtensionService service;

    @GetMapping("/api/ui/statistics/bt-extensions")
    @Operation(summary = "Combined BT extension counts by UTC hour or day",
            description = "Combines ban, public swarm and BTN-BNSP observations. Hidden charts return no points.")
    @ApiResponse(responseCode = "200", description = "Homepage trend", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Unsupported window")
    public Trend trend(@Parameter(description = "Window in days (1, 7, 14 or 30)")
                       @RequestParam(defaultValue = "30") int days) throws BusinessException {
        return service.trend(days);
    }
}
