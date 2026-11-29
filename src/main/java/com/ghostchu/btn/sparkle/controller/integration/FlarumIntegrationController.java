package com.ghostchu.btn.sparkle.controller.integration;

import com.ghostchu.btn.sparkle.controller.integration.dto.FlarumIntegrationModels.UserDataResponse;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.FlarumIntegrationService;
import com.ghostchu.btn.sparkle.service.FlarumIntegrationSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@RestController
@RequestMapping("/api/integrations/flarum")
public class FlarumIntegrationController {
    private final FlarumIntegrationService integrationService;
    private final FlarumIntegrationSettingsService settingsService;

    public FlarumIntegrationController(
            FlarumIntegrationService integrationService,
            FlarumIntegrationSettingsService settingsService
    ) {
        this.integrationService = integrationService;
        this.settingsService = settingsService;
    }

    @SecurityRequirement(name = "FlarumToken")
    @Operation(
            summary = "Read Flarum data for a GitHub account",
            description = "Resolves the supplied GitHub account ID to a Sparkle account for the configured Flarum instance. An unbound "
                    + "account is a successful lookup with bound=false and no account data. Bound responses respect display-name "
                    + "moderation and privacy, the visibility of points, and whether traffic statistics are enabled. Account IDs and "
                    + "byte totals are decimal strings.")
    @ApiResponse(
            responseCode = "200",
            description = "Linked account data or an explicit successful unbound result.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = UserDataResponse.class),
                examples = @ExampleObject(name = "unbound", summary = "No Sparkle account bound to this GitHub ID", value = """
                    {
                      "basicInfo": null,
                      "bound": false,
                      "btnUserId": null,
                      "generatedAt": "2026-01-01T12:00:00Z",
                      "githubUid": "12345678",
                      "points": null,
                      "privacy": null,
                      "rankings": null,
                      "traffic7d": null
                    }
                    """)))
    @ApiResponse(
            responseCode = "400",
            description = "The GitHub account ID must contain one to thirty-two digits after trimming.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "401",
            description = "The X-Sparkle-Token header is missing or does not match the configured Flarum token.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(
            responseCode = "503",
            description = "The Flarum token has not been configured on this instance.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @GetMapping("/user-by-github")
    public UserDataResponse userByGithub(
            @Parameter(
                name = "githubUid",
                in = ParameterIn.QUERY,
                description = "Numeric GitHub account ID, one to thirty-two digits. Use the ID assigned by GitHub.",
                required = true,
                schema = @Schema(type = "string", pattern = "^[0-9]{1,32}$"),
                example = "\"12345678\"")
            @RequestParam("githubUid") String githubUid,
            @Parameter(hidden = true) @RequestHeader(name = "X-Sparkle-Token", required = false) String providedToken
    ) throws BusinessException {
        verifyToken(providedToken);
        return integrationService.findByGithubUid(githubUid);
    }

    private void verifyToken(String providedToken) throws BusinessException {
        String expectedToken = settingsService.token();
        if (expectedToken.isBlank()) {
            throw new BusinessException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Flarum integration token is not configured"
            );
        }
        byte[] expected = expectedToken.getBytes(StandardCharsets.UTF_8);
        byte[] provided = providedToken == null
                ? new byte[0]
                : providedToken.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expected, provided)) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "Invalid integration token");
        }
    }
}
