package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.ApiTokenSummary;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreateApiTokenRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.UserApiTokenModels.CreatedApiToken;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.UserApiTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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

@RestController
@RequestMapping("/api/ui/api-tokens")
@RequiredArgsConstructor
public class UserApiTokenController {
    private final UserApiTokenService tokens;

    @GetMapping
    @Operation(summary = "List your API tokens",
            description = "Returns the current user's token metadata, including expired tokens, newest first. The full credential is only returned on creation.")
    public List<ApiTokenSummary> list(@AuthenticationPrincipal SparkleUserDetails principal) throws BusinessException {
        return tokens.list(requireUserId(principal));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a user API token",
            description = "Returns a new bearer credential exactly once. A user API token can also authorize this operation. Each account can store up to 25 tokens, including expired tokens.")
    @ApiResponse(responseCode = "201", description = "Token created", useReturnTypeSchema = true,
            headers = @Header(name = HttpHeaders.CACHE_CONTROL, description = "Prevents caching the credential",
                    schema = @Schema(type = "string", allowableValues = "no-store")))
    @ApiResponse(responseCode = "400", description = "Malformed request, invalid token name or invalid expiration time")
    @ApiResponse(responseCode = "409", description = "The account has 25 token records or account deletion is in progress")
    public CreatedApiToken create(@AuthenticationPrincipal SparkleUserDetails principal,
                                  @RequestBody CreateApiTokenRequest request,
                                  HttpServletResponse response) throws BusinessException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return tokens.create(requireUserId(principal), request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke your API token",
            description = "Permanently removes the token and invalidates it for subsequent requests. A user API token can authorize this operation, including revoking itself.")
    @ApiResponse(responseCode = "204", description = "Token revoked")
    @ApiResponse(responseCode = "400", description = "Invalid token identifier")
    @ApiResponse(responseCode = "404", description = "The current user has no token with that identifier")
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
