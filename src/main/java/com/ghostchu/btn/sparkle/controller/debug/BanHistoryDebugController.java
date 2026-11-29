package com.ghostchu.btn.sparkle.controller.debug;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.service.impl.BanHistoryServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.UserSwarmStatisticsServiceImpl;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.OffsetDateTime;
import java.util.StringJoiner;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.TASKS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;


@RestController
@RequestMapping("/debug/banHistory")
public class BanHistoryDebugController {

    @Autowired
    private BanHistoryServiceImpl banHistoryService;


    @Operation(
            summary = "Refresh ban history filter options",
            description = "Rebuilds the cached list of distinct ban module names used in the ban history filters. Requires an administrator.")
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
    @GetMapping("/executeRefreshDistinctModuleNamesCacheCron")
    public ResponseEntity<@NotNull String> executeRefreshDistinctModuleNamesCacheCron() {
        banHistoryService.refreshDistinctModuleNamesCache();
        return ResponseEntity.ok("OK!");
    }
}

