package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.VersionAlertModels.VersionAlertDelivery;
import com.ghostchu.btn.sparkle.controller.admin.dto.VersionAlertModels.VersionAlertMatch;
import com.ghostchu.btn.sparkle.controller.admin.dto.VersionAlertModels.VersionAlertRule;
import com.ghostchu.btn.sparkle.controller.admin.dto.VersionAlertModels.VersionAlertRuleInput;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.VersionAlertService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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

import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.APPLICATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/version-alerts")
@RequiredArgsConstructor
public class AdminVersionAlertController {
    private final VersionAlertService versionAlertService;

    @GetMapping
    @Operation(summary = "List version alert rules",
            description = "Lists software version notification rules with match settings, enable flags, email templates and "
                    + "update metadata.")
    @ApiResponse(responseCode = "200", description = "Configured version alert rules.",
            useReturnTypeSchema = true)
    public List<VersionAlertRule> list() {
        return versionAlertService.listRules();
    }

    @AuditWrite(module = APPLICATIONS, operation = CREATE)
    @PostMapping
    @Operation(summary = "Create a version alert rule",
            description = "Creates a client version alert rule used to match reported User-Agent values and notify affected "
                    + "users.")
    @ApiResponse(responseCode = "200", description = "Created alert rule.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A required rule field is absent, too long, or the semantic version requirement is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public VersionAlertRule create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "name": "Client update notice",
                      "enabled": true,
                      "product": "PeerBanHelper",
                      "versionRequirement": ">=9.0.0 <9.3.1",
                      "severity": "WARNING",
                      "subject": "Update your PeerBanHelper client",
                      "body": "Hello {{nickname}}. Please update PeerBanHelper from {{version}} to the latest release.",
                      "oncePerUser": true
                    }
                    """)))
            @RequestBody VersionAlertRuleInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    )
            throws BusinessException {
        return versionAlertService.create(input, principal == null ? null : principal.getUserId());
    }

    @AuditWrite(module = APPLICATIONS, operation = UPDATE)
    @PutMapping("/{id}")
    @Operation(summary = "Update a version alert rule",
            description = "Replaces the existing version alert rule and reloads the active rule list.")
    @ApiResponse(responseCode = "200", description = "Updated alert rule.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A required rule field is absent, too long, or the semantic version requirement is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The version alert rule does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public VersionAlertRule update(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Version alert rule identifier from the rules listing.")
            @PathVariable String id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "name": "Client update notice",
                      "enabled": true,
                      "product": "PeerBanHelper",
                      "versionRequirement": ">=9.0.0 <9.3.2",
                      "severity": "WARNING",
                      "subject": "Update your PeerBanHelper client",
                      "body": "Hello {{nickname}}. Please update PeerBanHelper from {{version}} to the latest release.",
                      "oncePerUser": true
                    }
                    """)))
            @RequestBody VersionAlertRuleInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    )
            throws BusinessException {
        return versionAlertService.update(id, input, principal == null ? null : principal.getUserId());
    }

    @AuditWrite(module = APPLICATIONS, operation = DELETE)
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a version alert rule",
            description = "Removes the version alert rule from future evaluations. Repeating the deletion for the same ID "
                    + "succeeds.")
    @ApiResponse(responseCode = "200", description = "Deletion complete. Returns an empty body.", content = @Content)
    public void delete(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Version alert rule identifier from the rules listing.")
            @PathVariable String id
    ) {
        versionAlertService.delete(id);
    }

    @AuditWrite(module = APPLICATIONS, operation = IGNORE)
    @PostMapping("/{id}/match")
    @Operation(summary = "Evaluate a sample User-Agent",
            description = "Evaluates a sample User-Agent against this rule without sending email. The result includes the "
                    + "extracted version when present.")
    @ApiResponse(responseCode = "200", description = "Evaluation result with the client version, if a version was recognized.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The request body is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The version alert rule does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public VersionAlertMatch match(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Version alert rule identifier from the rules listing.")
            @PathVariable String id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "userAgent": "PeerBanHelper/9.3.0"
                    }
                    """)))
            @RequestBody MatchRequest request
    )
            throws BusinessException {
        return versionAlertService.match(id, request.userAgent());
    }

    @AuditWrite(module = APPLICATIONS, operation = EXECUTE)
    @PostMapping("/{id}/test")
    @Operation(summary = "Send a version alert test email",
            description = "Evaluates a sample User-Agent and sends a test email if it matches. The response is the recorded "
                    + "test delivery.")
    @ApiResponse(responseCode = "200", description = "Recorded test delivery.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The recipient email is invalid or the sample User-Agent does not match the rule.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The version alert rule does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "The test email could not be delivered.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public VersionAlertDelivery test(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Version alert rule identifier from the rules listing.")
            @PathVariable String id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "recipient": "operator@example.invalid",
                      "userAgent": "PeerBanHelper/9.3.0"
                    }
                    """)))
            @RequestBody TestRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    )
            throws BusinessException {
        return versionAlertService.sendTest(
                id,
                request.recipient(),
                request.userAgent(),
                principal == null ? null : principal.getUserId()
        );
    }

    @GetMapping("/deliveries")
    @Operation(summary = "List recent version alert deliveries",
            description = "Returns recent automatic and test version alert delivery records, newest first, with outcome "
                    + "information.")
    @ApiResponse(responseCode = "200", description = "Recent delivery records, newest first.",
            useReturnTypeSchema = true)
    public List<VersionAlertDelivery> deliveries(
            @Parameter(name = "limit", in = ParameterIn.QUERY,
                description = "Requested record count, default 100. The effective count is between 1 and 200.")
            @RequestParam(defaultValue = "100") int limit
    ) {
        return versionAlertService.deliveries(limit);
    }

    public record MatchRequest(
            @Schema(description = "Sample User-Agent evaluated against this alert rule.",
                    example = "PeerBanHelper/9.3.0")
            String userAgent
    ) {
    }

    public record TestRequest(
            @Schema(description = "Recipient of the test email.", format = "email",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "operator@example.invalid")
            String recipient,
            @Schema(description = "Sample User-Agent that matches the rule.",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "PeerBanHelper/9.3.0")
            String userAgent
    ) {
    }
}
