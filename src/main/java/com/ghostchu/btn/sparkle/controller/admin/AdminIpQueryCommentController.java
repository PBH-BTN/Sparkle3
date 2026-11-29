package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpQueryCommentAdminModels.AdminCommentCreateRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpQueryCommentAdminModels.AdminCommentDetail;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpQueryCommentAdminModels.AdminCommentRow;
import com.ghostchu.btn.sparkle.controller.admin.dto.IpQueryCommentAdminModels.AdminCommentUpdateRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.ipquery.IpQueryCommentAdminService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONTENT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "IP query comment administration")
@RequestMapping("/api/admin/ip-query-comments")
@RequiredArgsConstructor
public class AdminIpQueryCommentController {
    private final IpQueryCommentAdminService commentService;

    @Operation(
            summary = "List IP query comments for moderation",
            description = "Searches comment contents and IDs. The scope filter matches comments on networks contained in "
                    + "the supplied IP address or CIDR."
    )
    @ApiResponse(responseCode = "200", description = "Page of comments and their current moderation state.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The IP scope or moderation status is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping
    public PageResult<AdminCommentRow> list(
            @Parameter(description = "One-based page number.")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Partial content match, or an exact numeric comment ID.")
            @RequestParam(defaultValue = "") String keyword,
            @Parameter(description = "Comment scope, as a single IPv4/IPv6 address or CIDR.")
            @RequestParam(defaultValue = "") String scope,
            @Parameter(description = "Optional moderation state. Accepted values are PENDING, APPROVED, REJECTED, and "
                    + "FAILED.")
            @RequestParam(defaultValue = "") String status,
            @Parameter(description = "Include soft-deleted comments when true.")
            @RequestParam(defaultValue = "false") boolean includeDeleted,
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator
    ) throws BusinessException {
        PageResult<AdminCommentRow> result = commentService.list(
                page,
                size,
                keyword,
                scope,
                status,
                includeDeleted
        );
        return administrator ? result : new PageResult<>(
                result.records().stream().map(AdminCommentRow::forModerator).toList(),
                result.current(), result.size(), result.total(), result.pages());
    }

    @Operation(
            summary = "Read an IP query comment and revisions",
            description = "Returns the current comment and its previous revisions."
    )
    @ApiResponse(responseCode = "200", description = "The current comment and previous revisions.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404",
            description = "The IP query comment does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/{id}")
    public AdminCommentDetail detail(
            @Parameter(description = "Numeric IP query comment ID.", required = true)
            @PathVariable long id,
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator
    ) throws BusinessException {
        return detailForRole(commentService.detail(id), administrator);
    }

    @Operation(
            summary = "Create an IP query comment",
            description = "Creates a comment in the selected IP scope. An omitted author uses the system identity. An "
                    + "omitted moderation status defaults to APPROVED."
    )
    @ApiResponse(responseCode = "200", description = "The created comment and its revision history.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The IP scope, author identifier, comment text, or requested moderation state is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The selected author does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "The requested moderation status is PENDING and AI moderation is disabled.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = CREATE, target = Target.COMMENT)
    @PostMapping
    public AdminCommentDetail create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "network": "192.0.2.0/24",
                      "content": "This reserved network is included for documentation.",
                      "moderationStatus": "APPROVED"
                    }
                    """)))
            @RequestBody AdminCommentCreateRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal,
            HttpServletRequest httpRequest
    ) throws BusinessException {
        return commentService.create(
                principal.getUserId(),
                request,
                httpRequest.getRemoteAddr(),
                httpRequest.getHeader("User-Agent")
        );
    }

    @Operation(
            summary = "Update an IP query comment",
            description = "Changes comment content or moderation status. Moderators may approve or reject the current "
                    + "revision. Editing content requires an administrator."
    )
    @ApiResponse(responseCode = "200", description = "The updated comment and its revision history.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The submitted text or requested moderation state is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The IP query comment does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "The comment is deleted, its revision changed, or AI moderation is disabled for the "
                    + "requested PENDING state.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = UPDATE, target = Target.COMMENT, targetVariable = "id")
    @PutMapping("/{id}")
    public AdminCommentDetail update(
            @Parameter(description = "Numeric IP query comment ID.", required = true)
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "content": "This block is reserved for documentation and examples.",
                      "moderationStatus": "APPROVED",
                      "revision": 3
                    }
                    """)))
            @RequestBody AdminCommentUpdateRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator,
            HttpServletRequest httpRequest
    ) throws BusinessException {
        if (!administrator) {
            if (request.content() != null || !("APPROVED".equals(request.moderationStatus())
                    || "REJECTED".equals(request.moderationStatus()))) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "You can only approve or reject a comment");
            }
            if (request.revision() == null) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Reload the comment before reviewing it");
            }
        }
        return detailForRole(commentService.update(
                principal.getUserId(),
                id,
                request,
                httpRequest.getRemoteAddr(),
                httpRequest.getHeader("User-Agent")
        ), administrator);
    }

    @Operation(
            summary = "Soft-delete an IP query comment",
            description = "Soft-deletes the comment and returns its updated detail. A moderator or administrator can restore it."
    )
    @ApiResponse(responseCode = "200", description = "The comment with its deletion state updated.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404",
            description = "The IP query comment does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = DELETE, target = Target.COMMENT, targetVariable = "id")
    @DeleteMapping("/{id}")
    public AdminCommentDetail delete(
            @Parameter(description = "Numeric IP query comment ID.", required = true)
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator
    ) throws BusinessException {
        return detailForRole(commentService.delete(principal.getUserId(), id), administrator);
    }

    @Operation(
            summary = "Restore a deleted IP query comment",
            description = "Restores a soft-deleted comment and returns the current detail."
    )
    @ApiResponse(responseCode = "200", description = "The restored comment with its current moderation status.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404",
            description = "The IP query comment does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = UPDATE, target = Target.COMMENT, targetVariable = "id")
    @PostMapping("/{id}/restore")
    public AdminCommentDetail restore(
            @Parameter(description = "Numeric IP query comment ID.", required = true)
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator
    ) throws BusinessException {
        return detailForRole(commentService.restore(principal.getUserId(), id), administrator);
    }

    @Operation(
            summary = "Queue an IP query comment for another review",
            description = "Queues the current revision for another AI moderation review."
    )
    @ApiResponse(responseCode = "200", description = "The comment with the updated moderation review status.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404",
            description = "The IP query comment does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "The comment is deleted or AI moderation is disabled.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = EXECUTE, target = Target.COMMENT, targetVariable = "id")
    @PostMapping("/{id}/reaudit")
    public AdminCommentDetail reaudit(
            @Parameter(description = "Numeric IP query comment ID.", required = true)
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal,
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator
    ) throws BusinessException {
        return detailForRole(commentService.reaudit(principal.getUserId(), id), administrator);
    }

    private static AdminCommentDetail detailForRole(AdminCommentDetail detail, boolean administrator) {
        return administrator ? detail : detail.forModerator();
    }
}
