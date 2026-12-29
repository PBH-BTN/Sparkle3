package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentPage;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CommentView;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.CreateCommentRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.LookupResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.IpQueryModels.UpdateCommentRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.ipquery.IpQueryCommentService;
import com.ghostchu.btn.sparkle.service.ipquery.IpQueryLookupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONTENT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "IP lookup and comments")
@RequestMapping("/api/ui/ip-query")
@RequiredArgsConstructor
public class IpQueryApiController {
    private final IpQueryLookupService lookupService;
    private final IpQueryCommentService commentService;

    @GetMapping("/lookup")
    @Operation(summary = "Look up an address or CIDR",
        description = "Only administrators and moderators can see swarm data from private torrents. Returns statistics and classifications for the supplied IPv4 or IPv6 address or CIDR, together with the applicable comment policy.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The filter, address, or request content is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public LookupResponse lookup(
            @Parameter(name = "query", in = ParameterIn.QUERY,
                description = "Literal IPv4 or IPv6 address or CIDR range.",
                required = true,
                schema = @Schema(type = "string"))
            @RequestParam("query") String query
    )
            throws BusinessException {
        return lookupService.lookup(query, null, true);
    }

    @GetMapping("/comments")
    @Operation(summary = "List visible IP comments",
        description = "Returns a page of visible comments for the requested address or range, the relevant reply quotes, and the current comment policy.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The filter, address, or request content is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public CommentPage comments(
            @Parameter(name = "scope", in = ParameterIn.QUERY,
                description = "Comment scope, as a single IPv4/IPv6 address or CIDR.",
                required = true,
                schema = @Schema(type = "string"))
            @RequestParam("scope") String scope,
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number. Values below one are treated as one.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "1"))
            @RequestParam(defaultValue = "1") int page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The server restricts the effective size to 1–50.",
                schema = @Schema(type = "integer", format = "int32", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return commentService.list(
                principal.getUserId(),
                scope,
                page,
                size
        );
    }

    @AuditWrite(module = CONTENT, operation = CREATE, target = Target.COMMENT)
    @PostMapping("/comments")
    @Operation(summary = "Publish an IP comment or reply",
        description = "Posts a new comment for the supplied address or CIDR. Supplying parentId creates a reply to a visible comment. New content follows the configured moderation policy.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The JSON body, comment scope, or comment content is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The parent comment is unavailable.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "IP comments are closed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "422", description = "The submitted text was rejected by the content moderation policy.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "429", description = "The caller reached the hourly comment limit.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public CommentView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = CreateCommentRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "content": "Observed in a recent swarm.",
                          "scope": "192.0.2.11"
                        }
                        """)
                    }))
            @RequestBody CreateCommentRequest request,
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

    @AuditWrite(module = CONTENT, operation = UPDATE, target = Target.COMMENT, targetVariable = "id")
    @PutMapping("/comments/{id}")
    @Operation(summary = "Edit your IP comment",
        description = "Updates a comment owned by the caller. Send the last received revision to detect concurrent changes.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The request body is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The comment belongs to another account or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The comment does not exist or is unavailable to the caller.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The comment was modified elsewhere, or IP comments are closed.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "422", description = "The submitted text was rejected by the content moderation policy.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public CommentView update(
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Numeric comment identifier returned by the comment list or create response.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = UpdateCommentRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "content": "Updated observation from the same swarm.",
                          "revision": 1
                        }
                        """)
                    }))
            @RequestBody UpdateCommentRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal,
            HttpServletRequest httpRequest
    ) throws BusinessException {
        return commentService.update(
                principal.getUserId(),
                id,
                request,
                httpRequest.getRemoteAddr(),
                httpRequest.getHeader("User-Agent")
        );
    }

    @AuditWrite(module = CONTENT, operation = DELETE, target = Target.COMMENT, targetVariable = "id")
    @DeleteMapping("/comments/{id}")
    @Operation(summary = "Delete your IP comment",
        description = "Removes a comment owned by the caller from the visible discussion.")
    @ApiResponse(responseCode = "200", description = "OK",
        content = @Content)
    @ApiResponse(responseCode = "403", description = "The comment belongs to another account or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The comment does not exist or is unavailable to the caller.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The comment changed before deletion could be applied.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void delete(
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Numeric comment identifier returned by the comment list or create response.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        commentService.delete(principal.getUserId(), id);
    }
}
