package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.StaffMessageRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.StaffMessageResult;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.UserMessageService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONTENT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;

@RestController
@RequestMapping("/api/admin/messages")
@RequiredArgsConstructor
public class AdminMessageController {
    private final UserMessageService messageService;

    @AuditWrite(module = CONTENT, operation = CREATE, target = Target.MESSAGE)
    @PostMapping
    @Operation(summary = "Dispatch a staff message",
            description = "Sends one staff message or broadcasts to active accounts. Returns a dispatch ID, count of recipients "
                    + "and remaining dispatch quota.")
    @ApiResponse(responseCode = "200", description = "Dispatch identifier, recipient count and remaining daily dispatch allowance.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The message fields or category are invalid, or the selected recipient is the caller.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The sender or selected recipient does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "No selected recipients can receive this notification.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "429", description = "The sender already reached the daily limit of 15 message dispatches.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public StaffMessageResult send(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "subject": "Scheduled maintenance",
                      "content": "The service will be read-only during the scheduled maintenance window.",
                      "category": "GENERAL_NOTICE",
                      "recipientId": 42,
                      "systemIdentity": true,
                      "forceEmail": false
                    }
                    """)))
            @RequestBody StaffMessageRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal,
            HttpServletRequest servletRequest
    ) throws BusinessException {
        if (principal == null
                || principal.getUser() == null
                || !AdminPolicy.hasModeratorAccess(principal.getUser())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Administrator or moderator access required");
        }
        return messageService.sendAsStaff(
                principal.getUserId(),
                request,
                servletRequest.getRemoteAddr(),
                servletRequest.getHeader("User-Agent")
        );
    }
}
