package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.constants.AvatarVisibility;
import com.ghostchu.btn.sparkle.constants.PointsVisibility;
import com.ghostchu.btn.sparkle.constants.UsernameVisibility;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.AdminUserView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.ModerationUserView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.UserRel;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import com.ghostchu.btn.sparkle.mapper.UserRelMapper;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AdminSuspensionService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.UserPrivacyService;
import com.ghostchu.btn.sparkle.service.UserPrivacySettings;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.points.PointsService;
import com.ghostchu.btn.sparkle.util.SuspensionStatus;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.USERS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@Slf4j
public class AdminUserController {
    private static final OffsetDateTime NEVER = OffsetDateTime.of(1970, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);

    private final IUserService userService;
    private final UserMapper userMapper;
    private final AdminSuspensionService suspensionService;
    private final IUserappService userappService;
    private final UserRelMapper userRelMapper;
    private final PointsService pointsService;
    private final UserPrivacyService userPrivacyService;

    @GetMapping
    @Operation(summary = "Search Sparkle accounts",
            description = "Searches account IDs, email addresses, and nicknames. Results are sorted by registration time, "
                    + "newest first.")
    @ApiResponse(responseCode = "200", description = "Page of accounts matching the supplied filters.",
            useReturnTypeSchema = true)
    public PageResult<AdminUserView> list(
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.")
            @RequestParam(defaultValue = "1") long page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") long size,
            @Parameter(name = "keyword", in = ParameterIn.QUERY,
                description = "Case-insensitive partial email or nickname match, or an exact numeric account ID.")
            @RequestParam(required = false) String keyword,
            @Parameter(name = "role", in = ParameterIn.QUERY,
                description = "Filter by assigned role. The user filter returns accounts whose only role is user.")
            @RequestParam(required = false) String role,
            @Parameter(name = "status", in = ParameterIn.QUERY,
                description = "Filter by active or banned. Omit for all accounts.")
            @RequestParam(required = false) String status
    ) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(100, Math.max(1, size));
        QueryWrapper<User> wrapper = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String search = keyword.trim();
            Long id = parseLong(search);
            wrapper.and(condition -> {
                condition.apply("LOWER(email) LIKE LOWER({0})", "%" + search + "%")
                        .or()
                        .apply("LOWER(nickname) LIKE LOWER({0})", "%" + search + "%");
                if (id != null) {
                    condition.or().eq("id", id);
                }
            });
        }
        if ("user".equals(role)) {
            wrapper.apply("roles = ARRAY['user']");
        } else if (role != null && !role.isBlank()) {
            wrapper.apply("{0} = ANY(roles)", role.trim());
        }
        applyStatusFilter(wrapper, status);
        wrapper.orderByDesc("register_at").orderByDesc("id");

        Page<User> result = userService.page(new Page<>(safePage, safeSize), wrapper);
        Map<Long, String> relations = loadGitHubRelations(result.getRecords());
        Map<Long, UserPrivacySettings> privacy = userPrivacyService.getAll(
                result.getRecords().stream().map(User::getId).toList()
        );
        List<AdminUserView> records = result.getRecords().stream()
                .map(user -> toView(
                        user,
                        relations.get(user.getId()),
                        privacy.getOrDefault(
                                user.getId(),
                                UserPrivacySettings.defaults(user.getId())
                        )
                ))
                .toList();
        return new PageResult<>(records, result.getCurrent(), result.getSize(), result.getTotal(), result.getPages());
    }

    @GetMapping("/moderation")
    @Operation(summary = "Search accounts for moderation",
            description = "Searches non-staff accounts by exact account ID or a publicly visible display name.")
    @ApiResponse(responseCode = "200", description = "Matching accounts and their current suspension status.",
            useReturnTypeSchema = true)
    public PageResult<ModerationUserView> moderationUsers(
            @Parameter(description = "One-based page number.")
            @RequestParam(defaultValue = "1") long page,
            @Parameter(description = "Requested page size, up to 100.")
            @RequestParam(defaultValue = "20") long size,
            @Parameter(description = "Exact account ID or partial public display name.")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "Filter by active or banned.")
            @RequestParam(required = false) String status
    ) {
        QueryWrapper<User> wrapper = new QueryWrapper<User>()
                .apply("NOT (roles && ARRAY['admin', 'moderator'])");
        if (keyword != null && !keyword.isBlank()) {
            String search = keyword.trim();
            Long id = parseLong(search);
            wrapper.and(condition -> {
                condition.apply("""
                        LOWER(nickname) LIKE LOWER({0})
                        AND (nickname_moderation_status IS NULL OR nickname_moderation_status = 'APPROVED')
                        AND EXISTS (SELECT 1 FROM user_privacy_settings privacy
                                    WHERE privacy.user_id = "user".id AND privacy.username_visibility = 'FULL')
                        """, "%" + search + "%");
                if (id != null) {
                    condition.or().eq("id", id);
                }
            });
        }
        applyStatusFilter(wrapper, status);
        wrapper.orderByDesc("register_at").orderByDesc("id");
        Page<User> result = userService.page(
                new Page<>(Math.max(1, page), Math.min(100, Math.max(1, size))), wrapper);
        var privacy = userPrivacyService.getAll(result.getRecords().stream().map(User::getId).toList());
        var records = result.getRecords().stream()
                .map(user -> moderationView(user, privacy.getOrDefault(user.getId(), UserPrivacySettings.defaults(user.getId()))))
                .toList();
        return new PageResult<>(records, result.getCurrent(), result.getSize(), result.getTotal(), result.getPages());
    }

    @AuditWrite(module = USERS, operation = UPDATE, target = Target.USER, targetVariable = "id")
    @PostMapping("/moderation/{id}/ban")
    @Operation(summary = "Suspend or restore a non-staff account",
            description = "Changes the suspension of a regular or supporter account. Staff accounts are outside this operation.")
    @ApiResponse(responseCode = "200", description = "Account and effective suspension status.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "The account does not exist or is outside this operation.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ModerationUserView moderateUserSuspension(
            @Parameter(description = "Numeric Sparkle account ID.")
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "suspend", value = """
                    {
                      "banned": true,
                      "reason": "Repeated violations after a warning."
                    }
                    """)))
            @RequestBody ModerationSuspensionRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (request.banned() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Choose whether to suspend or restore the account");
        }
        User user = suspensionService.moderateUserSuspension(
                principal.getUserId(), id, request.banned(), request.reason(), request.unbanAt());
        return moderationView(user, userPrivacyService.get(id));
    }

    @AuditWrite(module = USERS, operation = CREATE, target = Target.USER)
    @PostMapping
    @Operation(summary = "Create a Sparkle account",
            description = "Creates a local account with public profile and privacy settings. The base user role is included.")
    @ApiResponse(responseCode = "200", description = "Created account and its effective roles and visibility settings.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The email, nickname, or roles are invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The email is already registered.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @Transactional
    public AdminUserView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "email": "member@example.invalid",
                      "nickname": "Example Member",
                      "roles": [
                        "user"
                      ],
                      "avatarVisibility": "BLURRED",
                      "usernameVisibility": "FULL",
                      "pointsVisibility": "HIDDEN"
                    }
                    """)))
            @RequestBody CreateUserRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        validateUserValues(request.email(), request.nickname());
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userService.count(new QueryWrapper<User>().eq("email", email)) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already exists");
        }
        User user = new User()
                .setEmail(email)
                .setNickname(request.nickname().trim())
                .setAvatar(blankToDefault(request.avatarUrl(), "/img/anonymous-user.png"))
                .setNicknameModerationStatus("APPROVED")
                .setAvatarModerationStatus("APPROVED")
                .setRoles(normalizeRoles(request.roles(), request.role(), List.of("user")).toArray(String[]::new))
                .setRegisterAt(OffsetDateTime.now())
                .setLastLoginAt(NEVER);
        userService.save(user);
        if (user.roleNames().size() > 1) {
            log.info("Admin {} assigned roles {} to new user {}", operatorId(principal), user.roleNames(), user.getId());
        }
        userPrivacyService.ensure(user.getId());
        UserPrivacySettings privacy = userPrivacyService.update(
                user.getId(),
                request.avatarVisibility() == null
                        ? AvatarVisibility.BLURRED : request.avatarVisibility(),
                request.usernameVisibility() == null
                        ? UsernameVisibility.BLURRED : request.usernameVisibility(),
                request.pointsVisibility() == null
                        ? PointsVisibility.SHOW : request.pointsVisibility()
        );
        return toView(user, null, privacy);
    }

    @AuditWrite(module = USERS, operation = UPDATE, target = Target.USER, targetVariable = "id")
    @PutMapping("/{id}")
    @Operation(summary = "Update a Sparkle account",
            description = "Updates profile, privacy and roles. Send previousRoles to reject overwriting a concurrent role "
                    + "change.")
    @ApiResponse(responseCode = "200", description = "Updated account and its effective roles and visibility settings.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The email, nickname, or roles are invalid, or the caller tried to remove their own "
            + "administrator role.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The Sparkle account does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The email belongs to another account or previousRoles no longer matches.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @Transactional
    public AdminUserView update(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric Sparkle account ID.")
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "email": "member@example.invalid",
                      "nickname": "Updated Example Member",
                      "roles": [
                        "user",
                        "moderator"
                      ],
                      "previousRoles": [
                        "user"
                      ],
                      "avatarVisibility": "BLURRED",
                      "usernameVisibility": "FULL",
                      "pointsVisibility": "HIDDEN"
                    }
                    """)))
            @RequestBody UpdateUserRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        User user = userMapper.selectForUpdate(id);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        List<String> previousRoles = user.roleNames();
        if (request.previousRoles() != null && !new HashSet<>(request.previousRoles()).equals(Set.copyOf(previousRoles))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "user_roles_changed");
        }
        validateUserValues(request.email(), request.nickname());
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userService.count(new QueryWrapper<User>()
                .eq("email", email)
                .ne("id", id)) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already exists");
        }
        boolean unchangedLegacyRole = request.roles() == null && request.role() != null
                && user.getRole().equalsIgnoreCase(request.role().trim());
        List<String> roles = unchangedLegacyRole
                ? previousRoles : normalizeRoles(request.roles(), request.role(), previousRoles);
        if (principal != null && principal.getUserId() == id && !roles.contains("admin")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot remove your own admin role");
        }
        user.setEmail(email)
                .setNickname(request.nickname().trim())
                .setAvatar(blankToDefault(request.avatarUrl(), "/img/anonymous-user.png"))
                .setNicknameModerationStatus("APPROVED")
                .setAvatarModerationStatus("APPROVED")
                .setNicknameModerationReason(null)
                .setAvatarModerationReason(null);
        userService.updateById(user);
        if (!Set.copyOf(roles).equals(Set.copyOf(previousRoles))) {
            String[] updatedRoles = roles.toArray(String[]::new);
            userMapper.replaceRoles(id, updatedRoles);
            user.setRoles(updatedRoles);
            log.info("Admin {} changed roles for user {} from {} to {}", operatorId(principal), id, previousRoles, roles);
        }
        UserPrivacySettings privacy = userPrivacyService.update(
                id,
                request.avatarVisibility() == null
                        ? AvatarVisibility.BLURRED : request.avatarVisibility(),
                request.usernameVisibility() == null
                        ? UsernameVisibility.BLURRED : request.usernameVisibility(),
                request.pointsVisibility() == null
                        ? PointsVisibility.SHOW : request.pointsVisibility()
        );
        UserRel relation = userService.getUserRelByBindUserId(id);
        return toView(
                user,
                relation == null ? null : relation.getPlatformUserLogin(),
                privacy
        );
    }

    @AuditWrite(module = USERS, operation = UPDATE, target = Target.USER, targetVariable = "id")
    @PostMapping("/{id}/ban")
    @Operation(summary = "Suspend or restore a Sparkle account",
            description = "Changes account suspension. The response includes the effective suspension state.")
    @ApiResponse(responseCode = "200", description = "Account and its effective suspension status.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A suspension requires a reason of at most 500 characters. An automatic restore time must be in "
            + "the future. Administrators cannot suspend their own account.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The Sparkle account does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public AdminUserView setBanned(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric Sparkle account ID.")
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "banned": true,
                      "reason": "Account temporarily suspended pending review."
                    }
                    """)))
            @RequestBody BanUserRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        User user = requireUser(id);
        if (request.banned() && principal != null && principal.getUserId() == id) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot suspend your own account");
        }
        suspensionService.setUserSuspended(user, request.banned(), request.reason(), request.unbanAt());
        UserRel relation = userService.getUserRelByBindUserId(id);
        return toView(
                user,
                relation == null ? null : relation.getPlatformUserLogin(),
                userPrivacyService.get(id)
        );
    }

    @AuditWrite(module = USERS, operation = UPDATE, target = Target.USER, targetVariable = "id")
    @PostMapping("/{id}/points")
    @Operation(summary = "Adjust a Sparkle account balance",
            description = "Applies a signed points adjustment and returns the updated account.")
    @ApiResponse(responseCode = "200", description = "Account with the updated points balance.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The amount or reason is invalid, or the adjusted balance would be negative or exceed the "
            + "supported range.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The Sparkle account does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public AdminUserView adjustPoints(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric Sparkle account ID.")
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "amount": "250",
                      "reason": "Corrected missing points from a verified activity record."
                    }
                    """)))
            @RequestBody AdjustPointsRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        requireUser(id);
        long delta;
        try {
            delta = Long.parseLong(request.amount() == null ? "" : request.amount().trim());
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "A valid signed point amount is required"
            );
        }
        pointsService.adjustByAdmin(
                id,
                principal.getUserId(),
                delta,
                request.reason()
        );
        User updated = requireUser(id);
        UserRel relation = userService.getUserRelByBindUserId(id);
        return toView(
                updated,
                relation == null ? null : relation.getPlatformUserLogin(),
                userPrivacyService.get(id)
        );
    }

    @AuditWrite(module = USERS, operation = DELETE, target = Target.USER, targetVariable = "id")
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a Sparkle account",
            description = "Deletes an account after its owned BTN applications have been removed. All personal API tokens "
                    + "associated with a deleted account are revoked.")
    @ApiResponse(responseCode = "200", description = "Account deleted. Returns an empty body.", content = @Content)
    @ApiResponse(responseCode = "400", description = "The selected account is the caller's own account or a protected system account.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The Sparkle account does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The account still owns applications or could not be deleted.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @Transactional
    public void delete(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric Sparkle account ID.")
            @PathVariable long id,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) {
        requireUser(id);
        if (principal != null && principal.getUserId() == id) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot delete your own account");
        }
        if (userService.getSystemUids().contains(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "System users cannot be deleted");
        }
        long appCount = userappService.count(new QueryWrapper<Userapp>().eq("owner", id));
        if (appCount > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Delete this user's applications before deleting the account"
            );
        }
        if (!userService.removeById(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Unable to delete this user");
        }
        userRelMapper.delete(new QueryWrapper<UserRel>().eq("bind_user_id", id));
    }

    private Map<Long, String> loadGitHubRelations(List<User> users) {
        if (users.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = users.stream().map(User::getId).toList();
        Map<Long, String> relations = new HashMap<>();
        userRelMapper.selectList(new QueryWrapper<UserRel>().in("bind_user_id", ids))
                .forEach(relation -> relations.put(relation.getBindUserId(), relation.getPlatformUserLogin()));
        return relations;
    }

    private User requireUser(long id) {
        User user = userService.getById(id);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        return user;
    }

    private static void applyStatusFilter(QueryWrapper<User> wrapper, String status) {
        if ("banned".equalsIgnoreCase(status)) {
            wrapper.apply(SuspensionStatus.SUSPENDED_SQL);
        } else if ("active".equalsIgnoreCase(status)) {
            wrapper.apply(SuspensionStatus.NOT_SUSPENDED_SQL);
        }
    }

    private static ModerationUserView moderationView(User user, UserPrivacySettings privacy) {
        boolean suspended = user.isSuspended();
        return new ModerationUserView(
                String.valueOf(user.getId()),
                user.isNicknamePubliclyVisible() && privacy.allowsFullUsername() ? user.getNickname() : null,
                user.getRegisterAt(),
                suspended ? user.getBannedAt() : null,
                suspended ? user.getBannedReason() : null,
                suspended ? user.getUnbanAt() : null
        );
    }

    private AdminUserView toView(
            User user,
            String githubLogin,
            UserPrivacySettings privacy
    ) {
        boolean suspended = user.isSuspended();
        return new AdminUserView(
                String.valueOf(user.getId()),
                user.getEmail(),
                user.getNickname(),
                user.getAvatarUrl(),
                user.getRole(),
                user.roleNames(),
                privacy.avatarVisibility().name(),
                privacy.usernameVisibility().name(),
                privacy.pointsVisibility().name(),
                user.getRegisterAt(),
                user.getLastLoginAt(),
                suspended ? user.getBannedAt() : null,
                suspended ? user.getBannedReason() : null,
                suspended ? user.getUnbanAt() : null,
                githubLogin,
                Long.toString(user.getScoreBytes() == null ? 0 : user.getScoreBytes())
        );
    }

    private void validateUserValues(String email, String nickname) {
        if (email == null || email.isBlank() || !email.contains("@")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid email is required");
        }
        if (email.trim().length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email must not exceed 255 characters");
        }
        if (nickname == null || nickname.isBlank() || nickname.trim().length() > 255) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Nickname is required and must not exceed 255 characters"
            );
        }
    }

    private List<String> normalizeRoles(List<String> roles, String legacyRole, List<String> currentRoles) {
        if (roles == null && legacyRole == null) {
            return currentRoles;
        }
        Set<String> result = new LinkedHashSet<>();
        result.add("user");
        if (roles == null) {
            String role = legacyRole.trim().toLowerCase(Locale.ROOT);
            if ("admin".equals(role) || "moderator".equals(role)) {
                result.add(role);
            }
            if ("supporter".equals(role) || currentRoles.contains("supporter")) {
                result.add("supporter");
            }
        } else {
            for (String role : roles) {
                if (role == null || !Set.of("user", "admin", "moderator", "supporter").contains(role)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select valid user roles");
                }
                result.add(role);
            }
        }
        return List.copyOf(result);
    }

    private Long operatorId(SparkleUserDetails principal) {
        return principal == null ? null : principal.getUserId();
    }

    private String blankToDefault(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private Long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    public record CreateUserRequest(
            @Schema(description = "Account email trimmed and converted to lowercase.",
                    maxLength = 255, requiredMode = Schema.RequiredMode.REQUIRED)
            String email,
            @Schema(description = "Account display name after trimming.",
                    minLength = 1, maxLength = 255, requiredMode = Schema.RequiredMode.REQUIRED)
            String nickname,
            @Schema(description = "Avatar URL. A missing or blank value uses the default avatar.")
            String avatarUrl,
            @Schema(description = "Optional single-role input used when roles is omitted.")
            String role,
            @ArraySchema(arraySchema = @Schema(description = "Assigned roles. The server always includes user."),
                    schema = @Schema(allowableValues = {"user", "admin", "moderator", "supporter"}))
            List<String> roles,
            @Schema(description = "Controls whether other users see the original, blurred, or hidden avatar.")
            AvatarVisibility avatarVisibility,
            @Schema(description = "Controls whether other users see the full or blurred display name.")
            UsernameVisibility usernameVisibility,
            @Schema(description = "Controls whether other users see the account's points.")
            PointsVisibility pointsVisibility
    ) {
    }

    public record UpdateUserRequest(
            @Schema(description = "Account email trimmed and converted to lowercase.",
                    maxLength = 255, requiredMode = Schema.RequiredMode.REQUIRED)
            String email,
            @Schema(description = "Account display name after trimming.",
                    minLength = 1, maxLength = 255, requiredMode = Schema.RequiredMode.REQUIRED)
            String nickname,
            @Schema(description = "Avatar URL. A missing or blank value uses the default avatar.")
            String avatarUrl,
            @Schema(description = "Optional single-role input used when roles is omitted.")
            String role,
            @ArraySchema(arraySchema = @Schema(description = "New assigned roles. The server always includes user."),
                    schema = @Schema(allowableValues = {"user", "admin", "moderator", "supporter"}))
            List<String> roles,
            @Schema(description = "Optional prior role list used to reject concurrent role changes.")
            List<String> previousRoles,
            @Schema(description = "Controls whether other users see the original, blurred, or hidden avatar.")
            AvatarVisibility avatarVisibility,
            @Schema(description = "Controls whether other users see the full or blurred display name.")
            UsernameVisibility usernameVisibility,
            @Schema(description = "Controls whether other users see the account's points.")
            PointsVisibility pointsVisibility
    ) {
    }

    public record ModerationSuspensionRequest(
            @Schema(description = "Use true to suspend the account or false to restore it.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            Boolean banned,
            @Schema(description = "Audit reason required when suspending the account.", maxLength = 500)
            String reason,
            @Schema(description = "Optional future date-time for automatic restoration.")
            OffsetDateTime unbanAt
    ) {
    }

    public record BanUserRequest(
            @Schema(description = "Use true to suspend the account or false to restore it.")
            boolean banned,
            @Schema(description = "Audit reason required when suspending the account.", maxLength = 500)
            String reason,
            @Schema(description = "Optional future date-time for automatic restoration.")
            OffsetDateTime unbanAt
    ) {
    }

    public record AdjustPointsRequest(
            @Schema(description = "Nonzero signed 64-bit delta encoded as a decimal string. Negative values subtract points.",
                    requiredMode = Schema.RequiredMode.REQUIRED, example = "250")
            String amount,
            @Schema(description = "The audit reason for the points adjustment.",
                    minLength = 1, maxLength = 500, requiredMode = Schema.RequiredMode.REQUIRED)
            String reason
    ) {
    }
}
