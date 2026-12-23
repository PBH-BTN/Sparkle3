package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.ApplicationCredentials;
import com.ghostchu.btn.sparkle.controller.ui.userapp.dto.UserApplicationDto;
import com.ghostchu.btn.sparkle.exception.AccessDeniedException;
import com.ghostchu.btn.sparkle.exception.UserApplicationNotFoundException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.IUserappsHeartbeatService;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService;
import com.ghostchu.btn.sparkle.service.RuleSubscriptionService.SelectableRuleset;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.APPLICATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "BTN applications")
@RequestMapping("/api/ui/userapps")
@RequiredArgsConstructor
public class UserApplicationApiController {
    private final IUserappService userappService;
    private final IUserappsHeartbeatService heartbeatService;
    private final com.ghostchu.btn.sparkle.service.UserApplicationBypassService bypassService;
    private final RuleSubscriptionService ruleSubscriptionService;

    @GetMapping
    @Operation(summary = "List BTN applications",
        description = "Lists the caller's BTN applications, newest first. Includes recent heartbeat IP addresses seen in the past hour and the last recorded User-Agent; active bypass-enabled applications also expose those addresses as exemptIps. Credentials are supplied on creation and secret reset.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public List<UserApplicationDto> list(@AuthenticationPrincipal SparkleUserDetails userDetails) {
        requirePrincipal(userDetails);
        var applications = userappService.getUserAppsByUserId(userDetails.getUserId())
                .stream()
                .sorted((a, b) -> {
                    if (a.getCreatedAt() == null) return 1;
                    if (b.getCreatedAt() == null) return -1;
                    return b.getCreatedAt().compareTo(a.getCreatedAt());
                })
                .toList();
        var appIds = applications.stream()
                .map(application -> application.getId())
                .toList();
        Map<Long, LinkedHashSet<String>> ipsByApp = new HashMap<>();
        if (!appIds.isEmpty()) {
            OffsetDateTime endAt = OffsetDateTime.now();
            var heartbeats = heartbeatService.fetchHeartBeatsByUserAppIdsInTimeRange(
                    appIds,
                    endAt.minusHours(1),
                    endAt
            );
            for (var heartbeat : heartbeats) {
                ipsByApp.computeIfAbsent(heartbeat.getUserappId(), ignored -> new LinkedHashSet<>())
                        .add(heartbeat.getIp().getHostAddress());
            }
        }
        return applications.stream()
                .map(application -> {
                    List<String> heartbeatIps = new ArrayList<>(ipsByApp.getOrDefault(
                            application.getId(),
                            new LinkedHashSet<>()
                    ));
                    List<String> exemptIps = Boolean.TRUE.equals(application.getBtnBypass()) && !application.isSuspended()
                            ? heartbeatIps
                            : List.of();
                    return new UserApplicationDto(application, exemptIps, heartbeatIps);
                })
                .toList();
    }

    @GetMapping("/rulesets")
    @Operation(summary = "List selectable BTN rulesets",
        description = "Lists all currently available dynamic, manual, and IP tag rulesets that can be included or excluded for a BTN application.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public List<SelectableRuleset> listRulesets(@AuthenticationPrincipal SparkleUserDetails userDetails) {
        requirePrincipal(userDetails);
        return ruleSubscriptionService.listSelectableRulesets();
    }

    @GetMapping("/{appId}/bypass-ips")
    @Operation(summary = "List BTN application bypass addresses",
        description = "Lists the approved bypass addresses for an application owned by the current user.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "The application belongs to another account.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The requested resource or application credential was not found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public List<com.ghostchu.btn.sparkle.service.UserApplicationBypassService.BypassIp> bypassIps(
            @Parameter(name = "appId", in = ParameterIn.PATH,
                description = "Public identifier of the BTN application.",
                required = true,
                schema = @Schema(type = "string"))
            @PathVariable String appId, @AuthenticationPrincipal SparkleUserDetails userDetails)
            throws UserApplicationNotFoundException, AccessDeniedException {
        return bypassService.list(requireOwnedApplication(appId,userDetails));
    }

    @AuditWrite(module = APPLICATIONS, operation = CREATE, target = Target.APPLICATION)
    @PostMapping
    @Operation(summary = "Create a BTN application",
        description = "Creates a BTN application for the current user and returns its application credentials. Save the secret from the creation response.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The application name is missing or exceeds 100 characters after trimming.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The browser CSRF token is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ApplicationCredentials create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = CreateUserApplicationRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "comment": "Home BTN client"
                        }
                        """)
                    }))
            @RequestBody CreateUserApplicationRequest request,
            @AuthenticationPrincipal SparkleUserDetails userDetails,
            HttpServletRequest servletRequest
    ) {
        requirePrincipal(userDetails);
        String comment = validateComment(request == null ? null : request.comment());
        var application = userappService.createUserAppForUser(
                userDetails.getUserId(),
                comment,
                InetAddress.ofLiteral(servletRequest.getRemoteAddr())
        );
        return credentials(application);
    }

    @AuditWrite(module = APPLICATIONS, operation = UPDATE, target = Target.APPLICATION, targetVariable = "appId")
    @PutMapping("/{appId}")
    @Operation(summary = "Update a BTN application",
        description = "Updates the display name and rule subscription settings for a BTN application owned by the current user.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The application name or rule filter configuration is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "The application belongs to another account or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "No BTN application has the supplied identifier.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public UserApplicationDto update(
            @Parameter(name = "appId", in = ParameterIn.PATH,
                description = "Public identifier of the BTN application.",
                required = true,
                schema = @Schema(type = "string"))
            @PathVariable String appId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = UpdateUserApplicationRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "comment": "Home BTN client",
                          "useManagedRules": false,
                          "ruleFilterMode": "BLACKLIST",
                          "ruleFilterSets": ["ip_denylist:manual:aria2"]
                        }
                        """)
                    }))
            @RequestBody UpdateUserApplicationRequest request,
            @AuthenticationPrincipal SparkleUserDetails userDetails
    ) throws UserApplicationNotFoundException, AccessDeniedException {
        var application = requireOwnedApplication(appId, userDetails);
        String comment = validateComment(request == null ? null : request.comment());
        boolean useManagedRules = request == null || request.useManagedRules() == null || request.useManagedRules();
        String mode;
        try {
            mode = RuleSubscriptionService.normalizeMode(request == null ? null : request.ruleFilterMode());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
        List<String> selectedSets = RuleSubscriptionService.normalizeSelectedKeys(
                request == null ? null : request.ruleFilterSets()
        );
        var updated = userappService.updateUserApplication(
                application.getId(),
                comment,
                useManagedRules,
                mode,
                selectedSets
        );
        OffsetDateTime endAt = OffsetDateTime.now();
        var heartbeats = heartbeatService.fetchHeartBeatsByUserAppIdsInTimeRange(
                List.of(updated.getId()),
                endAt.minusHours(1),
                endAt
        );
        LinkedHashSet<String> ips = new LinkedHashSet<>();
        for (var heartbeat : heartbeats) {
            ips.add(heartbeat.getIp().getHostAddress());
        }
        List<String> heartbeatIps = new ArrayList<>(ips);
        List<String> exemptIps = Boolean.TRUE.equals(updated.getBtnBypass()) && !updated.isSuspended()
                ? heartbeatIps
                : List.of();
        return new UserApplicationDto(updated, exemptIps, heartbeatIps);
    }

    @AuditWrite(module = APPLICATIONS, operation = UPDATE, target = Target.APPLICATION, targetVariable = "appId")
    @PostMapping("/{appId}/reset-secret")
    @Operation(summary = "Reset a BTN application secret",
        description = "Replaces the secret for a BTN application owned by the current user. Existing application clients must update their credential.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "The application belongs to another account or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "No BTN application has the supplied identifier.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ApplicationCredentials resetSecret(
            @Parameter(name = "appId", in = ParameterIn.PATH,
                description = "Public identifier of the BTN application.",
                required = true,
                schema = @Schema(type = "string"))
            @PathVariable String appId,
            @AuthenticationPrincipal SparkleUserDetails userDetails
    )
            throws UserApplicationNotFoundException, AccessDeniedException {
        var application = requireOwnedApplication(appId, userDetails);
        return credentials(userappService.resetUserApplicationSecret(application.getId()));
    }

    @AuditWrite(module = APPLICATIONS, operation = UPDATE, target = Target.APPLICATION, targetVariable = "appId")
    @PostMapping("/{appId}/resetAppSecret")
    @Operation(summary = "Reset a BTN application secret using the legacy URL", deprecated = true,
            description = "Compatibility alias for POST /api/ui/userapps/{appId}/reset-secret. The old secret stops working when reset succeeds.",
            parameters = @Parameter(name = "appId", in = ParameterIn.PATH, required = true,
                    description = "Public identifier of the BTN application."))
    @ApiResponse(responseCode = "200", description = "The new BTN application credentials.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "403", description = "The application belongs to another account or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "No BTN application has the supplied identifier.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ApplicationCredentials resetAppSecret(@PathVariable String appId,
                                                 @AuthenticationPrincipal SparkleUserDetails userDetails)
            throws UserApplicationNotFoundException, AccessDeniedException {
        return resetSecret(appId, userDetails);
    }

    @AuditWrite(module = APPLICATIONS, operation = DELETE, target = Target.APPLICATION, targetVariable = "appId")
    @DeleteMapping("/{appId}")
    @Operation(summary = "Delete your BTN application",
        description = "Deletes a BTN application owned by the caller.")
    @ApiResponse(responseCode = "200", description = "OK",
        content = @Content)
    @ApiResponse(responseCode = "403", description = "The application belongs to another account or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The requested resource or application credential was not found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void delete(
            @Parameter(name = "appId", in = ParameterIn.PATH,
                description = "Public identifier of the BTN application.",
                required = true,
                schema = @Schema(type = "string"))
            @PathVariable String appId,
            @AuthenticationPrincipal SparkleUserDetails userDetails
    )
            throws UserApplicationNotFoundException, AccessDeniedException {
        var application = requireOwnedApplication(appId, userDetails);
        userappService.deleteUserAppById(application.getId());
    }

    private String validateComment(String rawComment) {
        if (rawComment == null || rawComment.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Application name is required");
        }
        String trimmed = rawComment.trim();
        if (trimmed.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Application name must not exceed 100 characters");
        }
        return trimmed;
    }

    private com.ghostchu.btn.sparkle.entity.Userapp requireOwnedApplication(
            String appId,
            SparkleUserDetails userDetails
    ) throws UserApplicationNotFoundException, AccessDeniedException {
        requirePrincipal(userDetails);
        var application = userappService.getUserAppByAppId(appId);
        if (application == null) {
            throw new UserApplicationNotFoundException();
        }
        if (!Objects.equals(application.getOwner(), userDetails.getUserId())) {
            throw new AccessDeniedException("Permission denied");
        }
        return application;
    }

    private void requirePrincipal(SparkleUserDetails userDetails) {
        if (userDetails == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    private ApplicationCredentials credentials(com.ghostchu.btn.sparkle.entity.Userapp application) {
        return new ApplicationCredentials(
                new UserApplicationDto(application, List.of()),
                application.getAppId(),
                application.getAppSecret()
        );
    }

    public record CreateUserApplicationRequest(
            @Schema(description = "Application name, with surrounding whitespace removed.", minLength = 1,
                    maxLength = 100, requiredMode = Schema.RequiredMode.REQUIRED)
            String comment
    ) {
    }

    public record UpdateUserApplicationRequest(
            @Schema(description = "Application name, with surrounding whitespace removed.", minLength = 1,
                    maxLength = 100, requiredMode = Schema.RequiredMode.REQUIRED)
            String comment,
            @Schema(description = "Whether to use the full BTN managed ruleset. Defaults to true.")
            Boolean useManagedRules,
            @Schema(description = "Filter mode when managed rules are disabled: BLACKLIST or WHITELIST. Defaults to BLACKLIST.")
            String ruleFilterMode,
            @Schema(description = "Ruleset keys selected in the blacklist or whitelist.")
            List<String> ruleFilterSets
    ) {
    }
}
