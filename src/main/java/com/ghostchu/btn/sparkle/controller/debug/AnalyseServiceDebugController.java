package com.ghostchu.btn.sparkle.controller.debug;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.service.impl.allowlist.AnalyseBtnBypassServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseRuleConcurrentDownloadServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseRuleOverDownloadServiceImpl;
import com.ghostchu.btn.sparkle.service.impl.denylist.AnalyseRuleUnTrustVoteServiceImpl;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.TASKS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;

@RestController
@RequestMapping("/debug/analyse")
public class AnalyseServiceDebugController {

    @Autowired
    private AnalyseRuleOverDownloadServiceImpl analyseRuleOverDownloadService;
    @Autowired
    private AnalyseRuleUnTrustVoteServiceImpl analyseRuleUnTrustVoteService;
    @Autowired
    private AnalyseRuleConcurrentDownloadServiceImpl analyseRuleConcurrentDownloadService;
    @Autowired
    private AnalyseBtnBypassServiceImpl analyseBtnBypassServiceImpl;

    @Operation(
            summary = "Run over-download rule analysis",
            description = "Runs the analysis that generates BTN rules for peers whose downloads exceed the configured limits. Requires an administrator.")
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
    @RequestMapping("/executeAnalyseOverDownload")
    public String executeAnalyseOverDownload() {
        analyseRuleOverDownloadService.analyseOverDownload();
        return "OK!";
    }

    @Operation(
            summary = "Run untrusted-peer vote analysis",
            description = "Runs the analysis that generates BTN rules using recent qualifying ban reports and votes. Requires an administrator.")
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
    @RequestMapping("/executeAnalyseUnTrustVote")
    public String executeAnalyseUnTrustVote() {
        analyseRuleUnTrustVoteService.analyseUntrusted();
        return "OK!";
    }

    @Operation(
            summary = "Run concurrent download rule analysis",
            description = "Runs the analysis that generates BTN rules for excessive concurrent download activity. Requires an administrator.")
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
    @RequestMapping("/executeAnalyseConcurrentDownload")
    public String executeAnalyseConcurrentDownload() {
        analyseRuleConcurrentDownloadService.analyseConcurrentDownload();
        return "OK!";
    }

    @Operation(
            summary = "Regenerate BTN bypass rules",
            description = "Runs the BTN bypass analysis against the current eligible application addresses. Requires an administrator.")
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
    @RequestMapping("/executeAnalyseBtnBypass")
    public String executeAnalyseBtnBypassImpl() {
        analyseBtnBypassServiceImpl.analyseBtnBypass();
        return "OK!";
    }
}
