package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.ApiTokenSummary;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreateApiTokenRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreatedApiToken;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.UserApiTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.ACCOUNT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;

@RestController
@Tag(name = "User API tokens")
@RequestMapping("/api/ui/api-tokens")
@RequiredArgsConstructor
public class UserApiTokenController {
    private final UserApiTokenService tokens;

    @GetMapping
    @Operation(summary = "List your API tokens",
        description = "Returns the current user's token metadata, including expired tokens, newest first. The full credential is only returned on creation.")
    @ApiResponse(responseCode = "200", description = "Metadata for all tokens owned by the current account.",
        content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = ApiTokenSummary.class)),
            examples = @ExampleObject(name = "response", value = """
                [
                  {
                    "createdAt": "2026-11-01T12:00:00Z",
                    "expiresAt": null,
                    "id": "27b931f7-6983-49d5-9468-240adef37ab7",
                    "name": "Report automation",
                    "prefix": "sbt_EXAMPLE_"
                  }
                ]
                """)))
    @ApiResponse(responseCode = "403", description = "The session account is unavailable.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public List<ApiTokenSummary> list(@AuthenticationPrincipal SparkleUserDetails principal) throws BusinessException {
        return tokens.list(requireUserId(principal));
    }

    @AuditWrite(module = ACCOUNT, operation = CREATE, target = Target.TOKEN)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a user API token",
        description = "Returns a new bearer credential exactly once. A user API token can also authorize this operation. Each account can store up to 25 tokens, including expired tokens.")
    @ApiResponse(responseCode = "201", description = "Token created",
        headers = @Header(name = "Cache-Control", description = "Prevents caching the credential", schema = @Schema(type = "string", example = "no-store")),
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = CreatedApiToken.class),
            examples = @ExampleObject(name = "response", value = """
                {
                  "createdAt": "2026-11-01T12:00:00Z",
                  "expiresAt": "2030-01-01T00:00:00Z",
                  "id": "27b931f7-6983-49d5-9468-240adef37ab7",
                  "name": "Report automation",
                  "prefix": "sbt_EXAMPLE_",
                  "token": "sbt_EXAMPLE_EXAMPLE_EXAMPLE_EXAMPLE_EXAMPLE_000"
                }
                """)))
    @ApiResponse(responseCode = "400", description = "The JSON body, token name, or expiration time is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The session account is unavailable or its CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The account has 25 token records, including expired tokens, or account deletion is in progress.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public CreatedApiToken create(
            @AuthenticationPrincipal SparkleUserDetails principal,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = CreateApiTokenRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "expiresAt": "2030-01-01T00:00:00Z",
                          "name": "Report automation"
                        }
                        """)
                    }))
            @RequestBody CreateApiTokenRequest request,
            HttpServletResponse response
    ) throws BusinessException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return tokens.create(requireUserId(principal), request);
    }

    @AuditWrite(module = ACCOUNT, operation = DELETE, target = Target.TOKEN, targetVariable = "id")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke your API token",
        description = "Permanently removes the token and invalidates it for subsequent requests. A user API token can authorize this operation, including revoking itself.")
    @ApiResponse(responseCode = "204", description = "Token revoked",
        content = @Content)
    @ApiResponse(responseCode = "400", description = "The token identifier is not a UUID.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The session account is unavailable or its CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The caller has no token with the supplied identifier.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void revoke(@AuthenticationPrincipal SparkleUserDetails principal,
                       @Parameter(description = "The token identifier returned by the list or create operation",
                               schema = @Schema(type = "string", format = "uuid")) @PathVariable String id)
            throws BusinessException {
        long userId = requireUserId(principal);
        UUID tokenId;
        try {
            tokenId = UUID.fromString(id);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Invalid API token ID.");
        }
        if (!tokenId.toString().equalsIgnoreCase(id)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Invalid API token ID.");
        }
        tokens.revoke(userId, tokenId);
    }

    private static long requireUserId(SparkleUserDetails principal) throws BusinessException {
        if (principal == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return principal.getUserId();
    }
}
