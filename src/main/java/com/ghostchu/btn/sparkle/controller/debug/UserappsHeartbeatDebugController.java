package com.ghostchu.btn.sparkle.controller.debug;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.service.impl.SwarmTrackerServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.UserIPWarningServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.UserappsHeartbeatServiceImpl;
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
@RequestMapping("/debug/userappsHeartbeat")
public class UserappsHeartbeatDebugController {

    @Autowired
    private UserappsHeartbeatServiceImpl service;
    @Autowired
    private UserIPWarningServiceImpl userIPWarningService;


    @Operation(
            summary = "Run BTN heartbeat retention cleanup",
            description = "Invokes the cleanup of heartbeat records older than the configured retention period. Requires an administrator.")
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
    @GetMapping("/executeDeleteOldData")
    public ResponseEntity<@NotNull String> executeDeleteOldData() throws IOException {
        service.deleteOldData();
        return ResponseEntity.ok("OK!");
    }

    @Operation(
            summary = "Run BTN application IP warning scan",
            description = "Invokes the scan for application IP activity that meets the instance's warning criteria. Configured recipients "
                    + "may receive notifications. Requires an administrator.")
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
    @GetMapping("/executeUserIpWarningService")
    public ResponseEntity<@NotNull String> executeUserIpWarningService() throws IOException {
        userIPWarningService.userIpWarning();
        return ResponseEntity.ok("OK!");
    }
}

