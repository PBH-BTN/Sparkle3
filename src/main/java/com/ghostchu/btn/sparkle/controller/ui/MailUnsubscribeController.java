package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.audit.OperationAuditTrail;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.service.MailUnsubscribeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirementEntry;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import com.ghostchu.btn.sparkle.controller.ui.dto.MailUnsubscribeModels.*;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.ACCOUNT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Mail Unsubscribe")
@RequestMapping("/api/ui/mail-unsubscribe")
@RequiredArgsConstructor
public class MailUnsubscribeController {
    private final MailUnsubscribeService service;

    @GetMapping
    @Operation(summary = "List email unsubscribe options",
        description = "Returns the configurable email notification categories associated with the unsubscribe link.",
        security = @SecurityRequirement(name = "MailUnsubscribeToken"))
    @ApiResponse(responseCode = "200", description = "Unsubscribe preferences for the token's recipient.",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The unsubscribe link is invalid or has expired.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public List<Option> options(@Parameter(hidden = true) @RequestHeader("X-Unsubscribe-Token") String token) {
        return service.options(token);
    }

    @AuditWrite(module = ACCOUNT, operation = UPDATE, target = Target.USER)
    @PostMapping
    @Operation(summary = "Unsubscribe from selected notification emails",
        description = "Disables email notification for the supplied categories. Mandatory notification categories cannot be disabled.",
        security = {
                @SecurityRequirement(name = "MailUnsubscribeToken", combine = @SecurityRequirementEntry(name = "CsrfHeader")),
                @SecurityRequirement(name = "MailUnsubscribeToken", combine = @SecurityRequirementEntry(name = "UserApiToken"))
        })
    @ApiResponse(responseCode = "200", description = "The selected email preferences were updated.",
        content = @Content)
    @ApiResponse(responseCode = "400", description = "The unsubscribe link is invalid or expired, or the selected categories are invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void unsubscribe(
            @Parameter(hidden = true) @RequestHeader("X-Unsubscribe-Token") String token,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = Update.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "categories": [
                            "CHANGELOG",
                            "DAILY_ANNOUNCEMENT"
                          ]
                        }
                        """)
                    }))
            @RequestBody Update request
    ) {
        OperationAuditTrail.identifyVerifiedActor(service.unsubscribe(token, request.categories()));
    }

}
