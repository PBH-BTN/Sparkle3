package com.ghostchu.btn.sparkle.controller.debug;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.service.impl.GithubSyncServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.SwarmTrackerServiceImpl;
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

import java.io.IOException;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.TASKS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;


@RestController
@RequestMapping("/debug/swarmTracker")
public class SwarmTrackerDebugController {

    @Autowired
    private SwarmTrackerServiceImpl service;


    @Operation(
            summary = "Run swarm data retention cleanup",
            description = "Invokes the cleanup of old swarm observations according to the instance's retention settings. Requires an administrator.")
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
    @GetMapping("/executeDataRetentionCleanup")
    public ResponseEntity<@NotNull String> executeDataRetentionCleanup() throws IOException {
        service.cronDataRetentionCleanup();
        return ResponseEntity.ok("OK!");
    }
}

