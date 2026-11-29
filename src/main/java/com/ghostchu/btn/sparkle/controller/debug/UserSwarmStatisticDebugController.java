package com.ghostchu.btn.sparkle.controller.debug;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.service.impl.UserSwarmStatisticsServiceImpl;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.OffsetDateTime;
import java.util.StringJoiner;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.TASKS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;


@RestController
@RequestMapping("/debug/userSwarmStatistic")
public class UserSwarmStatisticDebugController {

    @Autowired
    private UserSwarmStatisticsServiceImpl userSwarmStatisticsService;

    @Operation(
            summary = "Calculate diagnostic swarm statistics for a user",
            description = "Calculates the requested account's swarm statistics over the preceding seven days and prints the diagnostic "
                    + "result. Requires an administrator.")
    @ApiResponse(
            responseCode = "200",
            description = "Plain-text diagnostic lines with the account ID and the computed result.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string")))
    @ApiResponse(
            responseCode = "302",
            description = "Anonymous callers are redirected to login. Authenticated callers without administrator access are redirected to the homepage.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference")))
    @GetMapping("/perUser/{uid}")
    public ResponseEntity<@NotNull String> debugPerUserSwarmStatistic(
            @Parameter(
                name = "uid",
                in = ParameterIn.PATH,
                description = "Numeric Sparkle account ID used for the calculation.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"),
                example = "1")
            @PathVariable("uid") Long uid
    ) {
        StringJoiner joiner = new StringJoiner("\n");
        joiner.add("DEBUG: Swarm Statistic for User " + uid);
        OffsetDateTime sevenDaysAgo = OffsetDateTime.now().minusDays(7);
        OffsetDateTime now = OffsetDateTime.now();
        var result = userSwarmStatisticsService.generateUserSwarmStatistics(uid, sevenDaysAgo, now);
        joiner.add("Result: " + result);
        return ResponseEntity.ok(joiner.toString());
    }

    @Operation(
            summary = "Start a swarm statistics refresh",
            description = "Requests a background refresh of stored user swarm statistics. The response reports whether the refresh started "
                    + "or was already in progress. Requires an administrator.")
    @ApiResponse(
            responseCode = "200",
            description = "Refresh dispatch outcome.",
            content = @Content(
                mediaType = "text/plain",
                schema = @Schema(type = "string", allowableValues = {"SWARM STATISTICS REFRESH STARTED", "REFRESH ALREADY RUNNING"}, example = "SWARM STATISTICS REFRESH STARTED")))
    @ApiResponse(
            responseCode = "302",
            description = "Anonymous callers are redirected to login. Authenticated callers without administrator access are redirected to the homepage.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference")))
    @AuditWrite(module = TASKS, operation = EXECUTE, target = Target.TASK, submitted = true, independent = true)
    @GetMapping("/executeCronUserSwarmStatisticsUpdate")
    public ResponseEntity<@NotNull String> debugPerUserSwarmStatistic() {
        boolean started = userSwarmStatisticsService.requestManualRefresh(null);
        return ResponseEntity.ok(started ? "SWARM STATISTICS REFRESH STARTED" : "REFRESH ALREADY RUNNING");
    }
}

