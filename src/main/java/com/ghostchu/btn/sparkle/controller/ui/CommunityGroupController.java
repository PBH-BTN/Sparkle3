package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.CommunityGroupPublicModels.GithubJoinResult;
import com.ghostchu.btn.sparkle.controller.ui.dto.CommunityGroupPublicModels.GithubStatusView;
import com.ghostchu.btn.sparkle.controller.ui.dto.CommunityGroupPublicModels.GroupView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.github.CommunityGroupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.INTEGRATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;

@RestController
@Tag(name = "Community Group")
@RequestMapping("/api/ui/community-groups")
@RequiredArgsConstructor
public class CommunityGroupController {
    private final CommunityGroupService groupService;

    @GetMapping
    @Operation(summary = "List community groups",
        description = "Lists enabled community groups and their available public links or GitHub membership options for the account.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public List<GroupView> list(@AuthenticationPrincipal SparkleUserDetails principal) {
        return groupService.listEnabled(userId(principal));
    }

    @GetMapping("/{id}/github-status")
    @Operation(summary = "Read GitHub group membership status",
        description = "Returns organization and team membership states for the linked GitHub account. A successful HTTP response may report NOT_LINKED, UNAVAILABLE or ERROR when membership cannot be read.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public GithubStatusView githubStatus(
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Identifier returned by the enabled community groups list.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        return groupService.status(userId(principal), id);
    }

    @AuditWrite(module = INTEGRATIONS, operation = CREATE, target = Target.GROUP, targetVariable = "id", independent = true)
    @PostMapping("/{id}/join")
    @Operation(summary = "Request a GitHub community invitation",
        description = "Requests a GitHub invitation for the linked account and the group's configured teams. An active or pending membership is returned without sending another invitation.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The group does not support GitHub invitations or the linked GitHub profile is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The account is unavailable or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The requested group is unavailable.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "503", description = "The GitHub community integration is not configured.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public GithubJoinResult join(
            @Parameter(name = "id", in = ParameterIn.PATH,
                description = "Identifier returned by the enabled community groups list.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return groupService.join(userId(principal), id);
    }

    private long userId(SparkleUserDetails principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return principal.getUserId();
    }
}
