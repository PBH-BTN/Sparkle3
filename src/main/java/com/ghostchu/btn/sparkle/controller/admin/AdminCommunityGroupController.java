package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.CommunityGroupModels.GroupInput;
import com.ghostchu.btn.sparkle.controller.admin.dto.CommunityGroupModels.GroupView;
import com.ghostchu.btn.sparkle.controller.admin.dto.CommunityGroupModels.SettingsUpdateRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.CommunityGroupModels.SettingsView;
import com.ghostchu.btn.sparkle.controller.admin.dto.CommunityGroupModels.TeamValidationRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.CommunityGroupModels.TeamValidationResult;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.github.CommunityGroupService;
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
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Community group administration")
@RequestMapping("/api/admin/community-groups")
@RequiredArgsConstructor
public class AdminCommunityGroupController {
    private final CommunityGroupService groupService;

    @Operation(
            summary = "Read community group configuration",
            description = "Returns configured public-link and GitHub community groups, their teams and whether the GitHub "
                    + "credential is set."
    )
    @ApiResponse(responseCode = "200", description = "Community groups, teams and GitHub integration settings.",
            useReturnTypeSchema = true)
    @GetMapping
    public SettingsView settings() {
        return groupService.settings();
    }

    @Operation(
            summary = "Update GitHub community integration settings",
            description = "Updates the GitHub community API base URL and shared credential, returning whether the "
                    + "credential is configured."
    )
    @ApiResponse(responseCode = "200", description = "Updated community configuration and credential presence.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The GitHub community settings or API URL are invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.GROUP)
    @PutMapping("/settings")
    public SettingsView updateSettings(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "apiBaseUrl": "https://api.github.com",
                      "clearToken": false
                    }
                    """)))
            @RequestBody SettingsUpdateRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (request == null) {
            throw new BusinessException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "GitHub community settings are required");
        }
        groupService.updateSettings(
                request.personalAccessToken(),
                Boolean.TRUE.equals(request.clearToken()),
                request.apiBaseUrl(),
                principal == null ? null : principal.getUserId()
        );
        return groupService.settings();
    }

    @Operation(
            summary = "Create a community group",
            description = "Creates a localized public-link or GitHub community entry."
    )
    @ApiResponse(responseCode = "200", description = "Created group and its configured team assignments.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The group slug, type, localized text, destination, teams, or sort order is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "A group already uses this slug.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = CREATE, target = Target.GROUP)
    @PostMapping
    public GroupView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "slug": "project-forum",
                      "type": "LINK",
                      "titleZh": "项目论坛",
                      "titleEn": "Project forum",
                      "descriptionZh": "发布使用问题和建议。",
                      "descriptionEn": "Ask questions and share feedback.",
                      "url": "https://community.example.invalid/",
                      "enabled": true,
                      "sortOrder": 10
                    }
                    """)))
            @RequestBody GroupInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return groupService.create(input, principal == null ? null : principal.getUserId());
    }

    @Operation(
            summary = "Update a community group",
            description = "Replaces the selected group's localized text, destination, display settings and team "
                    + "assignments."
    )
    @ApiResponse(responseCode = "200", description = "Updated group configuration after replacing its team assignments.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The group slug, type, localized text, destination, teams, or sort order is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The community group does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "A group already uses this slug.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.GROUP, targetVariable = "id")
    @PutMapping("/{id}")
    public GroupView update(
            @Parameter(description = "Numeric community group ID.", required = true)
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "slug": "project-contributors",
                      "type": "GITHUB",
                      "titleZh": "项目贡献者",
                      "titleEn": "Project contributors",
                      "descriptionZh": "申请加入 GitHub 贡献者团队。",
                      "descriptionEn": "Request membership in the GitHub contributors team.",
                      "githubOrganization": "example-org",
                      "enabled": true,
                      "sortOrder": 20,
                      "teams": [
                        {
                          "slug": "contributors",
                          "name": "Contributors"
                        }
                      ]
                    }
                    """)))
            @RequestBody GroupInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return groupService.update(
                id,
                input,
                principal == null ? null : principal.getUserId()
        );
    }

    @Operation(
            summary = "Delete a community group",
            description = "Removes the community group configuration and its team assignments from Sparkle."
    )
    @ApiResponse(responseCode = "200", description = "The group configuration was removed.", content = @Content)
    @ApiResponse(responseCode = "404",
            description = "The community group does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = DELETE, target = Target.GROUP, targetVariable = "id")
    @DeleteMapping("/{id}")
    public void delete(
            @Parameter(description = "Numeric community group ID.", required = true)
            @PathVariable long id
    ) throws BusinessException {
        groupService.delete(id);
    }

    @Operation(
            summary = "Resolve and validate GitHub teams",
            description = "Looks up team slugs in a GitHub organization and returns each resolved team ID, slug and "
                    + "display name."
    )
    @ApiResponse(responseCode = "200", description = "The organization and the resolved team identifiers, slugs and names.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "The organization or team slugs are missing or invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403",
            description = "The caller lacks administrator access or GitHub denied the team lookup.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "GitHub could not locate the requested organization team.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409",
            description = "GitHub rejected the lookup as a conflict or failed validation.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502",
            description = "GitHub could not be reached or returned an unusable response.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503",
            description = "The GitHub community credential is not configured.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = INTEGRATIONS, operation = IGNORE)
    @PostMapping("/validate-teams")
    public TeamValidationResult validateTeams(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "organization": "example-org",
                      "teamSlugs": [
                        "contributors",
                        "documentation"
                      ]
                    }
                    """)))
            @RequestBody TeamValidationRequest request
    ) throws BusinessException {
        if (request == null) {
            throw new BusinessException(org.springframework.http.HttpStatus.BAD_REQUEST,
                    "GitHub team validation request is required");
        }
        return groupService.validateTeams(request.organization(), request.teamSlugs());
    }
}
