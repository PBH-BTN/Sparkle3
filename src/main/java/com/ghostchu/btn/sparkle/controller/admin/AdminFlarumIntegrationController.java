package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.FlarumIntegrationAdminModels.SettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.FlarumIntegrationAdminModels.UpdateTokenRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.FlarumIntegrationSettingsService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.INTEGRATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Flarum administration")
@RequestMapping("/api/admin/flarum-integration")
@RequiredArgsConstructor
public class AdminFlarumIntegrationController {
    private final FlarumIntegrationSettingsService settingsService;

    @Operation(
            summary = "Read Flarum integration status",
            description = "Returns whether a shared Flarum credential is configured, with its last update metadata when "
                    + "available."
    )
    @ApiResponse(responseCode = "200", description = "Flarum credential configuration status and update metadata.",
            useReturnTypeSchema = true)
    @GetMapping
    public SettingsView get() {
        return settingsService.view();
    }

    @Operation(
            summary = "Rotate or clear the Flarum credential",
            description = "Replaces or clears the Flarum integration credential. The response reports its configuration "
                    + "status."
    )
    @ApiResponse(responseCode = "200", description = "Flarum credential status after the update.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The replacement credential is missing or too short.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/token")
    public SettingsView updateToken(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "token": "replace-with-your-shared-token",
                      "clearToken": false
                    }
                    """)))
            @RequestBody UpdateTokenRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return settingsService.update(
                request.token(),
                Boolean.TRUE.equals(request.clearToken()),
                principal == null ? null : principal.getUserId()
        );
    }
}
