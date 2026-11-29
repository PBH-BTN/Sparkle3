package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserSwarmStatisticsService;
import com.ghostchu.btn.sparkle.service.dto.SwarmStatisticsStatusDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;

@RestController
@RequestMapping("/api/admin/swarm-statistics")
@RequiredArgsConstructor
public class AdminSwarmStatisticsController {
    private final IUserSwarmStatisticsService statisticsService;

    @GetMapping("/status")
    @Operation(summary = "Read swarm statistics status",
            description = "Returns swarm refresh configuration, current activity, and whether the most recently completed data "
                    + "is stale.")
    @ApiResponse(responseCode = "200", description = "Current statistics job state and last recorded execution.",
            useReturnTypeSchema = true)
    public SwarmStatisticsStatusDto status() {
        return statisticsService.getRefreshStatus();
    }

    @AuditWrite(module = DATA, operation = EXECUTE, submitted = true, independent = true)
    @PostMapping("/refresh")
    @Operation(summary = "Refresh swarm statistics",
            description = "Requests a background swarm statistics refresh and returns current status. A disabled or already "
                    + "active refresh does not start another run.")
    @ApiResponse(responseCode = "200", description = "Status when the manual refresh request was submitted.",
            useReturnTypeSchema = true)
    public SwarmStatisticsStatusDto refresh(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        statisticsService.requestManualRefresh(principal == null ? null : principal.getUserId());
        return statisticsService.getRefreshStatus();
    }
}
