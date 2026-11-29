package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.AuditEntry;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.AuditSettings;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.mail.MailAuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/mail/audit")
@RequiredArgsConstructor
public class AdminMailAuditController {
    private final MailAuditService mailAuditService;

    @GetMapping
    @Operation(summary = "List accepted SMTP deliveries",
            description = "Lists mail audit records from the last 30 days, newest first. Administrator access is required.")
    @ApiResponse(responseCode = "200", description = "Page of SMTP mail audit records.", useReturnTypeSchema = true)
    public PageResult<AuditEntry> list(
            @Parameter(description = "One-based page number.") @RequestParam(defaultValue = "1") long page,
            @Parameter(description = "Records per page, between 1 and 100.") @RequestParam(defaultValue = "20") int size
    ) {
        return mailAuditService.list(page, Math.clamp(size, 1, 100));
    }

    @GetMapping("/settings")
    @Operation(summary = "Read SMTP mail audit settings",
            description = "Returns the effective outbound audit switch and the independent blind-copy mailbox.")
    @ApiResponse(responseCode = "200", description = "Current audit switch and optional blind-copy mailbox.",
            useReturnTypeSchema = true)
    public AuditSettings settings() {
        return mailAuditService.settings();
    }

    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/settings")
    @Operation(summary = "Update SMTP mail audit settings",
            description = "Saves both settings for future SMTP deliveries. An empty address disables blind copying.")
    @ApiResponse(responseCode = "200", description = "Saved audit switch and optional blind-copy mailbox.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A setting is missing or the blind-copy mailbox is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public AuditSettings update(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", examples = @ExampleObject(value = """
                            {"enabled": true, "bccAddress": "audit@example.invalid"}
                            """)))
            @RequestBody AuditSettings request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return mailAuditService.update(request, principal == null ? null : principal.getUserId());
    }
}
