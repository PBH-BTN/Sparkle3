package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.InboxPage;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.UnreadMessageCount;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.UserMessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.ACCOUNT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Inbox")
@RequestMapping("/api/ui/messages")
@RequiredArgsConstructor
public class InboxApiController {
    private final UserMessageService messageService;

    @GetMapping
    @Operation(summary = "List inbox messages",
        description = "Lists the caller's inbox, including grouped direct-message conversations. The unreadOnly filter narrows the results to unread entries, with page size limited to 100.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public InboxPage list(
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number. Values below one are treated as one.",
                schema = @Schema(type = "integer", format = "int64", defaultValue = "1"))
            @RequestParam(defaultValue = "1") long page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The server restricts the effective size to 1–100.",
                schema = @Schema(type = "integer", format = "int64", defaultValue = "20"))
            @RequestParam(defaultValue = "20") long size,
            @Parameter(name = "unreadOnly", in = ParameterIn.QUERY,
                description = "When true, omit inbox entries that are already marked as read.",
                schema = @Schema(type = "boolean", defaultValue = "false"))
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return messageService.inbox(currentUserId(principal), page, size, unreadOnly);
    }

    @GetMapping("/{id}/conversation")
    @Operation(summary = "Read messages in an inbox conversation",
        description = "Lists messages in the direct conversation containing the selected inbox entry, restricted to the caller's copy and participants. Each page contains at most 100 messages.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "The selected message is not in an accessible direct conversation.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public InboxPage conversation(
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Identifier of the resource addressed by this operation.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long id,
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number. Values below one are treated as one.",
                schema = @Schema(type = "integer", format = "int64", defaultValue = "1"))
            @RequestParam(defaultValue = "1") long page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The server restricts the effective size to 1–100.",
                schema = @Schema(type = "integer", format = "int64", defaultValue = "20"))
            @RequestParam(defaultValue = "20") long size,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws com.ghostchu.btn.sparkle.exception.BusinessException {
        return messageService.conversation(currentUserId(principal), id, page, size);
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Count unread inbox messages",
        description = "Returns the number of unread messages in the caller's inbox.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public UnreadMessageCount unreadCount(
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return new UnreadMessageCount(messageService.unreadCount(currentUserId(principal)));
    }

    @AuditWrite(module = ACCOUNT, operation = UPDATE, target = Target.MESSAGE, targetVariable = "id")
    @PostMapping("/{id}/read")
    @Operation(summary = "Mark an inbox message as read",
        description = "Marks the addressed message as read for the current recipient. A missing or already read message leaves the inbox unchanged.")
    @ApiResponse(responseCode = "200", description = "OK",
        content = @Content)
    public void markRead(
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Inbox entry identifier returned by the message list.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        messageService.markRead(currentUserId(principal), id);
    }

    @AuditWrite(module = ACCOUNT, operation = UPDATE, target = Target.MESSAGE)
    @PostMapping("/read-all")
    @Operation(summary = "Mark all inbox messages as read",
        description = "Marks the current recipient's unread messages as read.")
    @ApiResponse(responseCode = "200", description = "OK",
        content = @Content)
    public void markAllRead(@AuthenticationPrincipal SparkleUserDetails principal) {
        messageService.markAllRead(currentUserId(principal));
    }

    @AuditWrite(module = ACCOUNT, operation = DELETE, target = Target.MESSAGE)
    @DeleteMapping("/read")
    @Operation(summary = "Clear read inbox messages",
        description = "Removes all read messages from the current recipient's inbox across all pages. Unread and sent messages are preserved.")
    @ApiResponse(responseCode = "200", description = "Read messages cleared, including when none matched.",
        content = @Content)
    public void clearRead(@AuthenticationPrincipal SparkleUserDetails principal) {
        messageService.clearRead(currentUserId(principal));
    }

    @AuditWrite(module = ACCOUNT, operation = DELETE, target = Target.MESSAGE, targetVariable = "id")
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete inbox entry",
        description = "Removes the addressed message from the caller's inbox. A missing or already deleted message leaves the inbox unchanged.")
    @ApiResponse(responseCode = "200", description = "OK",
        content = @Content)
    public void delete(
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Inbox entry identifier returned by the message list.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        messageService.delete(currentUserId(principal), id);
    }

    private long currentUserId(SparkleUserDetails principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return principal.getUserId();
    }
}
