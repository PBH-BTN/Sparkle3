package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.RunResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.SettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.TargetInput;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.TargetRunResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.TargetView;
import com.ghostchu.btn.sparkle.controller.admin.dto.GithubSyncModels.UpdateSettingsRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.github.AdminGithubSyncService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.INTEGRATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "GitHub rule synchronization")
@RequestMapping("/api/admin/github-sync")
@RequiredArgsConstructor
public class AdminGithubSyncController {
    private final AdminGithubSyncService service;

    @Operation(
            summary = "Read GitHub rule synchronization settings",
            description = "Returns the scheduled sync expression, GitHub credential presence, available rule sources and "
                    + "configured repository targets."
    )
    @ApiResponse(responseCode = "200", description = "Schedule, credential presence, rule sources and repository targets.",
            useReturnTypeSchema = true)
    @GetMapping
    public SettingsView get() throws BusinessException {
        return service.get();
    }

    @Operation(
            summary = "Update GitHub rule synchronization settings",
            description = "Changes scheduled GitHub rule synchronization and optionally rotates or clears its credential. "
                    + "The schedule reloads after the settings are saved."
    )
    @ApiResponse(responseCode = "200", description = "Updated schedule and current sources and targets.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The schedule is missing or its cron expression is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE)
    @PutMapping("/settings")
    public SettingsView updateSettings(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "schedule": "0 30 * * * *",
                      "clearToken": false
                    }
                    """)))
            @RequestBody UpdateSettingsRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return service.updateSettings(
                request,
                principal == null ? null : principal.getUserId()
        );
    }

    @Operation(
            summary = "Add a GitHub synchronization target",
            description = "Creates a GitHub repository file destination for one or more enabled rule sources."
    )
    @ApiResponse(responseCode = "200", description = "Created target with its sources and destination.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The destination is invalid or a requested rule source is missing, unknown, or unavailable.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "Another target writes to the same repository, branch, and file.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = CREATE)
    @PostMapping("/targets")
    public TargetView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "name": "Published manual rules",
                      "repositoryOwner": "example-org",
                      "repositoryName": "sparkle-rule-mirror",
                      "branchName": "main",
                      "filePath": "rules/manual-denylist.txt",
                      "enabled": false,
                      "sourceIds": [
                        "manual-rules"
                      ]
                    }
                    """)))
            @RequestBody TargetInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return service.create(input, principal == null ? null : principal.getUserId());
    }

    @Operation(
            summary = "Update a GitHub synchronization target",
            description = "Updates the selected destination and the rule sources assembled into its file."
    )
    @ApiResponse(responseCode = "200", description = "Updated target with its sources and destination.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The destination is invalid or a requested rule source is missing, unknown, or unavailable.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The GitHub synchronization target does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "Another target writes to the same repository, branch, and file.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE)
    @PutMapping("/targets/{id}")
    public TargetView update(
            @Parameter(description = "Numeric GitHub synchronization target ID.", required = true)
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "name": "Published manual rules",
                      "repositoryOwner": "example-org",
                      "repositoryName": "sparkle-rule-mirror",
                      "branchName": "main",
                      "filePath": "generated/manual-denylist.txt",
                      "enabled": false,
                      "sourceIds": [
                        "manual-rules"
                      ]
                    }
                    """)))
            @RequestBody TargetInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return service.update(id, input, principal == null ? null : principal.getUserId());
    }

    @Operation(
            summary = "Delete a GitHub synchronization target",
            description = "Removes the configured synchronization target. Existing files in the destination repository "
                    + "remain in place."
    )
    @ApiResponse(responseCode = "200", description = "The synchronization target was removed.", content = @Content)
    @ApiResponse(responseCode = "404",
            description = "The GitHub synchronization target does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = DELETE)
    @DeleteMapping("/targets/{id}")
    public void delete(
            @Parameter(description = "Numeric GitHub synchronization target ID.", required = true)
            @PathVariable long id
    ) throws BusinessException {
        service.delete(id);
    }

    @Operation(
            summary = "Run all enabled GitHub synchronization targets",
            description = "Runs enabled GitHub synchronization targets. Inspect each result for success, messages, and "
                    + "commit IDs when available."
    )
    @ApiResponse(responseCode = "200", description = "Aggregate counts and individual results for the attempted targets.",
            useReturnTypeSchema = true)
    @AuditWrite(module = INTEGRATIONS, operation = EXECUTE, submitted = true, independent = true)
    @PostMapping("/run")
    public RunResult runAll() {
        return service.runAll();
    }

    @Operation(
            summary = "Run one GitHub synchronization target",
            description = "Runs the selected enabled target. A GitHub write failure appears in the result with "
                    + "success=false."
    )
    @ApiResponse(responseCode = "200", description = "Result for the selected target, including commit ID when available.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The target is disabled.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The GitHub synchronization target does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = EXECUTE, independent = true)
    @PostMapping("/targets/{id}/run")
    public TargetRunResult runTarget(
            @Parameter(description = "Numeric GitHub synchronization target ID.", required = true)
            @PathVariable long id
    ) throws BusinessException {
        return service.runTarget(id);
    }
}
