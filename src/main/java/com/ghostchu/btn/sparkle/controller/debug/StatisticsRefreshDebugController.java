package com.ghostchu.btn.sparkle.controller.debug;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.service.impl.StatisticsRefreshServiceImpl;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestMapping;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.TASKS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;


@RestController
@RequestMapping("/debug/statisticsRefresh")
public class StatisticsRefreshDebugController {

    @Autowired
    private StatisticsRefreshServiceImpl service;


    @Operation(
            summary = "Refresh the cached ban counts",
            description = "Recalculates the ban totals used by the homepage. Requires an administrator.")
    @ApiResponse(
            responseCode = "200",
            description = "Acknowledges completion of the diagnostic invocation.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string", example = "OK!")))
    @ApiResponse(
            responseCode = "302",
            description = "Anonymous callers are redirected to login. Authenticated callers without administrator access are redirected to the homepage.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference")))
    @AuditWrite(module = TASKS, operation = EXECUTE, target = Target.TASK, independent = true)
    @GetMapping("/executeBanCountRefreshCron")
    public ResponseEntity<@NotNull String> executeBanCountRefreshCron() {
        service.onBanCountRefresh();
        return ResponseEntity.ok("OK!");
    }

    @Operation(
            summary = "Refresh the cached swarm counts",
            description = "Recalculates the swarm observations totals used by the homepage. Requires an administrator.")
    @ApiResponse(
            responseCode = "200",
            description = "Acknowledges completion of the diagnostic invocation.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string", example = "OK!")))
    @ApiResponse(
            responseCode = "302",
            description = "Anonymous callers are redirected to login. Authenticated callers without administrator access are redirected to the homepage.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference")))
    @AuditWrite(module = TASKS, operation = EXECUTE, target = Target.TASK, independent = true)
    @GetMapping("/executeSwarmTrackerRefreshCron")
    public ResponseEntity<@NotNull String> executeSwarmTrackerRefreshCron() {
        service.onSwarmTracker();
        return ResponseEntity.ok("OK!");
    }

    @Operation(
            summary = "Refresh the cached BTN application counts",
            description = "Recalculates the application totals used by the homepage. Requires an administrator.")
    @ApiResponse(
            responseCode = "200",
            description = "Acknowledges completion of the diagnostic invocation.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string", example = "OK!")))
    @ApiResponse(
            responseCode = "302",
            description = "Anonymous callers are redirected to login. Authenticated callers without administrator access are redirected to the homepage.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference")))
    @AuditWrite(module = TASKS, operation = EXECUTE, target = Target.TASK, independent = true)
    @GetMapping("/executeUserAppleRefreshCron")
    public ResponseEntity<@NotNull String> executeUserAppleRefreshCron() {
        service.onUserAppUpdate();
        return ResponseEntity.ok("OK!");
    }

    @Operation(
            summary = "Refresh the cached torrent count",
            description = "Recalculates the current torrent count for site statistics. Requires an administrator.")
    @ApiResponse(
            responseCode = "200",
            description = "Acknowledges completion of the diagnostic invocation.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string", example = "OK!")))
    @ApiResponse(
            responseCode = "302",
            description = "Anonymous callers are redirected to login. Authenticated callers without administrator access are redirected to the homepage.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference")))
    @AuditWrite(module = TASKS, operation = EXECUTE, target = Target.TASK, independent = true)
    @GetMapping("/executeTorrentUpdate")
    public ResponseEntity<@NotNull String> executeTorrentUpdate() {
        service.onTorrentUpdate();
        return ResponseEntity.ok("OK!");
    }

}

