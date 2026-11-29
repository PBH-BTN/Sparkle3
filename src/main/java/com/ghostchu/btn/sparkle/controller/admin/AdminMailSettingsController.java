package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.IngestionStatusView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.MailSettingsUpdate;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.MailSettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.Pop3View;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.SenderView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.SmtpView;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.TestResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.MailAdminModels.TestSmtpRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.mail.MailDeliveryException;
import com.ghostchu.btn.sparkle.service.mail.MailIngestionStatus;
import com.ghostchu.btn.sparkle.service.mail.MailReplyIngestionService;
import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings;
import com.ghostchu.btn.sparkle.service.mail.MailRuntimeSettings.SenderIdentity;
import com.ghostchu.btn.sparkle.service.mail.MailSettingsService;
import com.ghostchu.btn.sparkle.service.mail.SmtpMailService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/mail")
@RequiredArgsConstructor
public class AdminMailSettingsController {
    private final MailSettingsService settingsService;
    private final MailReplyIngestionService ingestionService;
    private final SmtpMailService smtpMailService;

    @GetMapping("/settings")
    @Operation(summary = "Read mail server settings",
            description = "Returns mail server and sender settings, whether passwords are configured, and reply ingestion "
                    + "status.")
    @ApiResponse(responseCode = "200", description = "Current SMTP and POP3 settings with credential-presence indicators.",
            useReturnTypeSchema = true)
    public MailSettingsView get() {
        return view(settingsService.get(), ingestionService.status());
    }

    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/settings")
    @Operation(summary = "Update mail server settings",
            description = "Updates SMTP delivery, POP3 reply ingestion, and sender identities. Use the clear-password controls "
                    + "to remove stored credentials.")
    @ApiResponse(responseCode = "200", description = "Mail settings after validation and save.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "An SMTP account or POP3 configuration has an invalid setting.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public MailSettingsView update(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "smtpEnabled": true,
                      "smtpHost": "smtp.example.invalid",
                      "smtpPort": 587,
                      "smtpSecurity": "STARTTLS",
                      "smtpAuth": false,
                      "smtpConnectionTimeoutSeconds": 10,
                      "smtpReadTimeoutSeconds": 15,
                      "smtpWriteTimeoutSeconds": 15,
                      "smtpFromAddress": "noreply@example.invalid",
                      "smtpFromName": "Sparkle BTN",
                      "pop3Enabled": false,
                      "pop3Port": 995,
                      "pop3Security": "SSL",
                      "pop3ConnectionTimeoutSeconds": 10,
                      "pop3PollIntervalSeconds": 60,
                      "pop3MaxMessagesPerPoll": 50,
                      "systemSender": {
                        "address": "alerts@example.invalid",
                        "name": "Sparkle BTN alerts"
                      },
                      "userSender": {
                        "address": "messages@example.invalid",
                        "name": "Sparkle BTN messages"
                      }
                    }
                    """)))
            @RequestBody MailSettingsUpdate request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (request == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Mail settings are required");
        }
        MailRuntimeSettings updated = settingsService.update(
                new MailSettingsService.UpdateRequest(
                        request.smtpEnabled(),
                        request.smtpHost(),
                        request.smtpPort(),
                        request.smtpUsername(),
                        blankToNull(request.smtpPassword()),
                        request.clearSmtpPassword(),
                        request.smtpSecurity(),
                        request.smtpAuth(),
                        request.smtpConnectionTimeoutSeconds(),
                        request.smtpReadTimeoutSeconds(),
                        request.smtpWriteTimeoutSeconds(),
                        request.smtpFromAddress(),
                        request.smtpFromName(),
                        request.pop3Enabled(),
                        request.pop3Host(),
                        request.pop3Port(),
                        request.pop3Username(),
                        blankToNull(request.pop3Password()),
                        request.clearPop3Password(),
                        request.pop3Security(),
                        request.pop3ReplyAddress(),
                        request.pop3PollIntervalSeconds(),
                        request.pop3ConnectionTimeoutSeconds(),
                        request.pop3MaxMessagesPerPoll(),
                        sender(request.systemSender()),
                        sender(request.userSender())
                ),
                principal == null ? null : principal.getUserId()
        );
        return view(updated, ingestionService.status());
    }

    @AuditWrite(module = CONFIGURATION, operation = EXECUTE, target = Target.SETTINGS, independent = true)
    @PostMapping("/settings/test-smtp")
    @Operation(summary = "Send an SMTP test message",
            description = "Sends a test email to the requested address using the saved SMTP settings and system sender.")
    @ApiResponse(responseCode = "200", description = "Outcome of delivering the test message.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The request body is missing or malformed, or no recipient was provided.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "The configured SMTP server did not deliver the test message.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public TestResult testSmtp(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "recipient": "operator@example.invalid"
                    }
                    """)))
            @RequestBody TestSmtpRequest request
    )
            throws BusinessException {
        if (request == null || request.recipient() == null || request.recipient().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Test recipient is required");
        }
        try {
            MailRuntimeSettings settings = settingsService.get();
            smtpMailService.send(
                    settings.systemSender(),
                    request.recipient(),
                    "[Sparkle BTN] SMTP configuration test",
                    "This message confirms that the backend-managed SMTP configuration is working.",
                    null
            );
            return new TestResult(true, "Test email sent");
        } catch (MailDeliveryException exception) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, exception.getMessage());
        }
    }

    @AuditWrite(module = CONFIGURATION, operation = EXECUTE, target = Target.SETTINGS, independent = true)
    @PostMapping("/settings/test-pop3")
    @Operation(summary = "Test POP3 reply ingestion",
            description = "Tests a connection with the saved POP3 settings.")
    @ApiResponse(responseCode = "200", description = "Result of connecting and authenticating to the configured mailbox.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "POP3 reply ingestion is disabled or incompletely configured.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "Connecting or authenticating to the configured POP3 server failed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public TestResult testPop3() throws BusinessException {
        ingestionService.testConnection();
        return new TestResult(true, "POP3 connection succeeded");
    }

    @AuditWrite(module = CONFIGURATION, operation = EXECUTE, target = Target.SETTINGS)
    @PostMapping("/settings/scan")
    @Operation(summary = "Scan the POP3 reply mailbox",
            description = "Runs an immediate POP3 reply scan and returns import status and counts.")
    @ApiResponse(responseCode = "200", description = "Reply scan result with processed counts.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "POP3 reply ingestion is disabled or incompletely configured.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "POP3 reply scanning is already running.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "The mail server did not complete the scan.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public IngestionStatusView scan() throws BusinessException {
        return map(ingestionService.scanNow(true));
    }

    private MailSettingsView view(MailRuntimeSettings settings, MailIngestionStatus status) {
        return new MailSettingsView(
                new SmtpView(
                        settings.smtp().enabled(),
                        settings.smtp().host(),
                        settings.smtp().port(),
                        settings.smtp().username(),
                        settings.smtp().security(),
                        settings.smtp().auth(),
                        settings.smtp().connectionTimeoutSeconds(),
                        settings.smtp().readTimeoutSeconds(),
                        settings.smtp().writeTimeoutSeconds(),
                        settings.smtp().fromAddress(),
                        settings.smtp().fromName()
                ),
                new Pop3View(
                        settings.pop3().enabled(),
                        settings.pop3().host(),
                        settings.pop3().port(),
                        settings.pop3().username(),
                        settings.pop3().security(),
                        settings.pop3().replyAddress(),
                        settings.pop3().pollIntervalSeconds(),
                        settings.pop3().connectionTimeoutSeconds(),
                        settings.pop3().maxMessagesPerPoll()
                ),
                new SenderView(
                        settings.systemSender().address(),
                        settings.systemSender().name()
                ),
                new SenderView(
                        settings.userSender().address(),
                        settings.userSender().name()
                ),
                !settings.smtp().password().isBlank(),
                !settings.pop3().password().isBlank(),
                map(status)
        );
    }

    private IngestionStatusView map(MailIngestionStatus status) {
        return new IngestionStatusView(
                status.running(),
                status.lastScanAt(),
                status.lastSuccessAt(),
                status.nextScanAt(),
                status.lastImported(),
                status.lastSkipped(),
                status.lastFailed(),
                status.totalImported(),
                status.lastError()
        );
    }

    private SenderIdentity sender(SenderView sender) {
        return sender == null ? null : new SenderIdentity(sender.address(), sender.name());
    }

    private String blankToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
