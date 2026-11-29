package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.constants.AvatarVisibility;
import com.ghostchu.btn.sparkle.constants.LifetimeTrafficVisibility;
import com.ghostchu.btn.sparkle.mapper.UserLifetimeTrafficMapper;
import com.ghostchu.btn.sparkle.constants.PointsVisibility;
import com.ghostchu.btn.sparkle.constants.UsernameVisibility;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.PrivacySettingsView;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.PrivacyResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.ContactEmailRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.ContactEmailResult;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.PublicUserProfileResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.UserProfileResponse;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.UserView;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.SendMessageRequest;
import com.ghostchu.btn.sparkle.controller.ui.dto.MessageModels.SendMessageResult;
import com.ghostchu.btn.sparkle.controller.ui.user.dto.UserRelDto;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.UserContactEmailService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.UserPublicProfileService;
import com.ghostchu.btn.sparkle.service.UserMessageService;
import com.ghostchu.btn.sparkle.util.UnitConverter;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.ACCOUNT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "User profiles and privacy")
@RequestMapping("/api/ui/user")
@RequiredArgsConstructor
public class UserApiController {
    private final IUserService userService;
    private final UserLifetimeTrafficMapper lifetimeTrafficMapper;
    private final UserPublicProfileService publicProfileService;
    private final UserContactEmailService contactEmailService;
    private final UserPrivacyService privacyService;
    private final UserMessageService userMessageService;

    @GetMapping("/profile")
    @Operation(summary = "Read your Sparkle profile",
        description = "Returns the caller's own account and privacy settings, linked account metadata, points and lifetime traffic.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "The requested account no longer exists.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public UserProfileResponse profile(@AuthenticationPrincipal SparkleUserDetails userDetails) {
        var user = requireCurrentUser(userDetails);
        var relation = userService.getUserRelByBindUserId(user.getId());
        long scoreBytes = user.getScoreBytes() == null ? 0 : user.getScoreBytes();
        return new UserProfileResponse(
                UserView.from(user, privacyService.get(user.getId())),
                relation == null ? null : new UserRelDto(relation),
                UnitConverter.autoUnit(scoreBytes),
                Long.toString(scoreBytes),
                lifetimeTrafficMapper.selectByUserId(user.getId())
        );
    }

    @GetMapping("/profile/{uid}")
    @Operation(summary = "Read another user's visible profile",
        description = "Reads the target profile according to visibility preferences and moderation state. Account fields hidden from the caller are omitted or masked.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "The requested account was not found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public PublicUserProfileResponse publicProfile(
            @Parameter(name = "uid", in = ParameterIn.PATH,
                description = "Sparkle account identifier.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long uid,
            @AuthenticationPrincipal SparkleUserDetails userDetails
    ) throws com.ghostchu.btn.sparkle.exception.BusinessException {
        var currentUser = requireCurrentUser(userDetails);
        return publicProfileService.profile(currentUser.getId(), uid);
    }

    @AuditWrite(module = ACCOUNT, operation = CREATE, target = Target.USER, targetVariable = "uid")
    @PostMapping("/profile/{uid}/email")
    @Operation(summary = "Send a contact email",
        description = "Sends a plain-text contact email when recipient and instance policies allow it. The subject and text limits are 80 and 2000 characters respectively. The response reports remaining sends out of 15 per day.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The plain-text subject or message is blank or exceeds 80 or 2000 characters respectively.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "Recipient or instance policy prohibits the contact email, or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The selected recipient could not be found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "429", description = "The sender reached the daily limit of 15 contact emails.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "502", description = "The mail service could not deliver the message.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ContactEmailResult sendContactEmail(
            @Parameter(name = "uid", in = ParameterIn.PATH,
                description = "Sparkle account identifier.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long uid,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ContactEmailRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "content": "Can you help with my application settings?",
                          "subject": "Question about BTN"
                        }
                        """)
                    }))
            @RequestBody ContactEmailRequest request,
            @AuthenticationPrincipal SparkleUserDetails userDetails,
            HttpServletRequest httpRequest
    ) throws com.ghostchu.btn.sparkle.exception.BusinessException {
        var currentUser = requireCurrentUser(userDetails);
        return contactEmailService.send(
                currentUser.getId(),
                uid,
                request,
                httpRequest.getRemoteAddr(),
                httpRequest.getHeader("User-Agent")
        );
    }

    @AuditWrite(module = ACCOUNT, operation = CREATE, target = Target.USER, targetVariable = "uid", independent = true)
    @PostMapping("/profile/{uid}/message")
    @Operation(summary = "Send a direct message",
        description = "Sends a direct inbox message when recipient policy allows it. The subject and content limits are 500 and 20000 characters respectively. The response reports remaining sends out of 15 per day.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The subject or message is blank or exceeds 500 or 20000 characters respectively.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "Recipient policy prohibits the direct message, or the browser CSRF token is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The selected recipient could not be found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "429", description = "The sender reached the daily limit of 15 direct messages.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public SendMessageResult sendMessage(
            @Parameter(name = "uid", in = ParameterIn.PATH,
                description = "Sparkle account identifier.",
                required = true,
                schema = @Schema(type = "integer", format = "int64"))
            @PathVariable long uid,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = SendMessageRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "content": "Can you help with my application settings?",
                          "subject": "Question about BTN"
                        }
                        """)
                    }))
            @RequestBody SendMessageRequest request,
            @AuthenticationPrincipal SparkleUserDetails userDetails,
            HttpServletRequest httpRequest
    ) throws com.ghostchu.btn.sparkle.exception.BusinessException {
        var currentUser = requireCurrentUser(userDetails);
        return userMessageService.sendFromUser(
                currentUser.getId(),
                uid,
                request,
                httpRequest.getRemoteAddr(),
                httpRequest.getHeader("User-Agent")
        );
    }

    @GetMapping("/privacy")
    @Operation(summary = "Read your privacy settings",
        description = "Returns the account's effective visibility settings for avatar, nickname, points and lifetime traffic.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "The requested account no longer exists.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public PrivacyResponse privacy(@AuthenticationPrincipal SparkleUserDetails userDetails) {
        var user = requireCurrentUser(userDetails);
        return new PrivacyResponse(
                PrivacySettingsView.from(privacyService.get(user.getId()))
        );
    }

    @AuditWrite(module = ACCOUNT, operation = UPDATE, target = Target.USER)
    @PutMapping("/privacy")
    @Operation(summary = "Update your privacy settings",
        description = "Updates the caller's visibility settings. Avatar, nickname and points visibility are required. Omitting lifetime traffic visibility preserves its current value.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The request body is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The requested account no longer exists.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public PrivacyResponse updatePrivacy(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = PrivacyUpdateRequest.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "avatarVisibility": "BLURRED",
                          "lifetimeTrafficVisibility": "SHOW",
                          "pointsVisibility": "HIDDEN",
                          "usernameVisibility": "FULL"
                        }
                        """)
                    }))
            @RequestBody PrivacyUpdateRequest request,
            @AuthenticationPrincipal SparkleUserDetails userDetails
    ) {
        if (request == null
                || request.avatarVisibility() == null
                || request.usernameVisibility() == null
                || request.pointsVisibility() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "All privacy options are required"
            );
        }
        var user = requireCurrentUser(userDetails);
        privacyService.update(
                user.getId(),
                request.avatarVisibility(),
                request.usernameVisibility(),
                request.pointsVisibility(),
                request.lifetimeTrafficVisibility()
        );
        return privacy(userDetails);
    }

    private com.ghostchu.btn.sparkle.entity.User requireCurrentUser(SparkleUserDetails userDetails) {
        if (userDetails == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        var user = userService.getById(userDetails.getUserId());
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        return user;
    }

    public record PrivacyUpdateRequest(
            @Schema(description = "Avatar Visibility.")
            AvatarVisibility avatarVisibility,
            @Schema(description = "Username Visibility.")
            UsernameVisibility usernameVisibility,
            @Schema(description = "Points Visibility.")
            PointsVisibility pointsVisibility,
            @Schema(description = "Lifetime Traffic Visibility.")
            LifetimeTrafficVisibility lifetimeTrafficVisibility
    ) {
    }
}
