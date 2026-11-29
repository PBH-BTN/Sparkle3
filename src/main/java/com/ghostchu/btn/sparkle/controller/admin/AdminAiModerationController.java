package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.AiModerationAdminView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.AiModerationSettingsUpdate;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.AiModerationSettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.IpQueryCommentSettingsUpdate;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.IpQueryCommentSettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.ModerationJobView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.ModerationMetricsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.ModerationQueueView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.ModerationTestRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.ModerationTestResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.AiModerationAdminModels.RequeueResult;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.ai.AiModerationService;
import com.ghostchu.btn.sparkle.service.ai.AiModerationSettings;
import com.ghostchu.btn.sparkle.service.ai.AiModerationSettingsService;
import com.ghostchu.btn.sparkle.service.ai.OpenAiModerationClient;
import com.ghostchu.btn.sparkle.service.ipquery.IpQueryCommentService;
import com.ghostchu.btn.sparkle.service.ipquery.IpQuerySettingsService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONTENT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "AI moderation")
@RequestMapping("/api/admin/ai-moderation")
@RequiredArgsConstructor
public class AdminAiModerationController {
    private final AiModerationSettingsService settingsService;
    private final AiModerationService moderationService;
    private final OpenAiModerationClient moderationClient;
    private final IpQuerySettingsService querySettingsService;
    private final IpQueryCommentService commentService;

    @Operation(
            summary = "Read AI moderation settings and status",
            description = "Returns AI moderation and IP comment settings, provider credential presence, and queue "
                    + "metrics."
    )
    @ApiResponse(responseCode = "200", description = "Settings, credential presence, and moderation job metrics.",
            useReturnTypeSchema = true)
    @GetMapping
    public AiModerationAdminView get() {
        return view();
    }

    @GetMapping("/queue")
    @Operation(summary = "Read the moderation queue",
            description = "Returns queue metrics and recent jobs. Provider diagnostics require an administrator.")
    @ApiResponse(responseCode = "200", description = "Moderation queue status.", useReturnTypeSchema = true)
    public ModerationQueueView queue(
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator
    ) {
        return queueView(administrator);
    }

    @Operation(
            summary = "Update AI moderation provider settings",
            description = "Updates the moderation provider, review rubric, retry settings, and avatar review options."
    )
    @ApiResponse(responseCode = "200", description = "Updated moderation provider settings and current job metrics.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The moderation settings, credential, URL, model, rubric, timeout, or retry limit are "
                    + "invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = UPDATE)
    @PutMapping("/settings")
    public AiModerationAdminView updateSettings(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "enabled": false,
                      "baseUrl": "https://moderation.example.invalid/v1",
                      "model": "comment-review-model",
                      "rubric": "Approve discussion about IP observations. Reject spam and personal information.",
                      "timeoutSeconds": 30,
                      "maxAttempts": 3,
                      "moderateAvatars": false
                    }
                    """)))
            @RequestBody AiModerationSettingsUpdate request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (request == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "AI moderation settings are required");
        }
        settingsService.update(
                new AiModerationSettingsService.UpdateRequest(
                        request.enabled(),
                        request.baseUrl(),
                        blankToNull(request.apiKey()),
                        request.clearApiKey(),
                        request.model(),
                        request.rubric(),
                        request.timeoutSeconds(),
                        request.maxAttempts(),
                        request.moderateAvatars()
                ),
                principal == null ? null : principal.getUserId()
        );
        return view();
    }

    @Operation(
            summary = "Update IP query comment settings",
            description = "Updates whether IP comments can be written or viewed, their maximum length, and the "
                    + "per-account hourly limit."
    )
    @ApiResponse(responseCode = "200", description = "Updated IP query comment settings and current moderation status.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The comment settings, maximum length, or hourly limit are invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = UPDATE)
    @PutMapping("/comments")
    public AiModerationAdminView updateComments(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "commentsEnabled": true,
                      "commentsVisible": true,
                      "maxLength": 2000,
                      "hourlyLimit": 15
                    }
                    """)))
            @RequestBody IpQueryCommentSettingsUpdate request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (request == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "IP query comment settings are required");
        }
        querySettingsService.update(
                request.commentsEnabled(),
                request.commentsVisible(),
                request.maxLength(),
                request.hourlyLimit(),
                principal == null ? null : principal.getUserId()
        );
        return view();
    }

    @Operation(
            summary = "Test the moderation provider",
            description = "Reviews sample content against the configured AI moderation provider and returns its decision, "
                    + "categories, and confidence."
    )
    @ApiResponse(responseCode = "200", description = "Moderation verdict for the supplied sample.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "A non-blank test sample is required.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502",
            description = "The moderation provider did not return a usable decision.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = EXECUTE, independent = true)
    @PostMapping("/test")
    public ModerationTestResult test(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "content": "This network entry was observed during a maintenance window."
                    }
                    """)))
            @RequestBody ModerationTestRequest request
    )
            throws BusinessException {
        if (request == null
                || request.content() == null
                || request.content().isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Test content is required");
        }
        OpenAiModerationClient.Verdict verdict;
        try {
            verdict = moderationClient.review(
                    settingsService.get(),
                    "COMMENT",
                    "管理员配置测试",
                    request.content().trim(),
                    null
            );
        } catch (IllegalStateException exception) {
            throw new BusinessException(
                    HttpStatus.BAD_GATEWAY,
                    exception.getMessage()
            );
        }
        return new ModerationTestResult(
                verdict.approved(),
                verdict.reason(),
                verdict.categories(),
                verdict.confidence()
        );
    }

    @Operation(
            summary = "Queue all comments for another review",
            description = "Enqueues IP query comments again for moderation and returns the number enqueued."
    )
    @ApiResponse(responseCode = "200", description = "Number of comments queued for review.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409",
            description = "AI moderation is disabled.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = EXECUTE)
    @PostMapping("/comments/requeue")
    public RequeueResult requeueAll() throws BusinessException {
        return new RequeueResult(commentService.requeueAll());
    }

    @Operation(
            summary = "Retry failed moderation jobs",
            description = "Retries failed moderation jobs. The optional contentType limits which jobs are retried."
    )
    @ApiResponse(responseCode = "200", description = "Number of jobs reset for retry.",
            useReturnTypeSchema = true)
    @AuditWrite(module = CONTENT, operation = EXECUTE)
    @PostMapping("/jobs/retry")
    public RequeueResult retry(
            @Parameter(description = "Optional moderation content type, such as COMMENT, USERNAME or AVATAR. Omit to retry "
                    + "failed jobs of all types.")
            @RequestParam(required = false) String contentType
    ) {
        return new RequeueResult(moderationService.retryFailed(contentType));
    }

    private AiModerationAdminView view() {
        AiModerationSettings settings = settingsService.get();
        var commentSettings = querySettingsService.get();
        var queue = queueView(true);
        return new AiModerationAdminView(
                new AiModerationSettingsView(
                        settings.enabled(),
                        settings.baseUrl(),
                        settings.apiKeyConfigured(),
                        settings.model(),
                        settings.rubric(),
                        settings.timeoutSeconds(),
                        settings.maxAttempts(),
                        settings.moderateAvatars()
                ),
                new IpQueryCommentSettingsView(
                        commentSettings.commentsEnabled(),
                        commentSettings.commentsVisible(),
                        commentSettings.maxLength(),
                        commentSettings.hourlyLimit()
                ),
                queue.metrics(), queue.recentJobs(), queue.generatedAt()
        );
    }

    private ModerationQueueView queueView(boolean administrator) {
        var metrics = moderationService.metrics();
        return new ModerationQueueView(
                new ModerationMetricsView(
                        metrics.pending(),
                        metrics.running(),
                        metrics.approved(),
                        metrics.rejected(),
                        metrics.failed()
                ),
                moderationService.recentJobs(25).stream()
                        .map(job -> new ModerationJobView(
                                job.getId(),
                                job.getContentType(),
                                job.getContentRefId(),
                                job.getContentVersion(),
                                job.getSubjectUserId(),
                                job.getStatus(),
                                job.getAttemptCount() == null ? 0 : job.getAttemptCount(),
                                job.getMaxAttempts() == null ? 0 : job.getMaxAttempts(),
                                administrator ? job.getProviderModel() : null,
                                job.getRejectionReason(),
                                administrator ? job.getLastError() : null,
                                job.getCreatedAt(),
                                job.getCompletedAt()
                        ))
                        .toList(),
                OffsetDateTime.now()
        );
    }

    private String blankToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
