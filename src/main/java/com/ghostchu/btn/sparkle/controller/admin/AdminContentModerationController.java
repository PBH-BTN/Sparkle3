package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.ContentModerationAdminModels.DictionaryUpdate;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.moderation.ContentModerationService;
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
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONTENT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Content moderation")
@RequestMapping("/api/admin/content-moderation")
@RequiredArgsConstructor
public class AdminContentModerationController {
    private final ContentModerationService service;

    @Operation(
            summary = "Read content moderation dictionary settings",
            description = "Returns the moderation dictionary and its activation state, version and moderation counters."
    )
    @ApiResponse(responseCode = "200", description = "The dictionary, current version and moderation counters.",
            useReturnTypeSchema = true)
    @GetMapping
    public ContentModerationService.Settings get() {
        return service.settings();
    }

    @Operation(
            summary = "Replace the moderation dictionary",
            description = "Replaces the moderation dictionary. Enabling matching requires at least one dictionary entry."
    )
    @ApiResponse(responseCode = "200", description = "Saved moderation dictionary settings and current counters.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The submitted dictionary version or word list is invalid, or an enabled dictionary has no "
                    + "entries.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "The dictionary changed after the specified version was read.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping
    public ContentModerationService.Settings save(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "enabled": true,
                      "version": "7",
                      "words": "example spam phrase\\nexample prohibited advertisement"
                    }
                    """)))
            @RequestBody DictionaryUpdate request,
            @AuthenticationPrincipal SparkleUserDetails principal
    )
            throws BusinessException {
        service.save(request.version(), request.enabled(), request.words(), principal.getUserId());
        return service.settings();
    }
}
