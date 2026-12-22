package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.AdminApplicationView;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.ApplicationCredentials;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.AdminSuspensionService;
import com.ghostchu.btn.sparkle.service.IUserService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.util.SuspensionStatus;
import com.google.common.primitives.Longs;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.APPLICATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/userapps")
@RequiredArgsConstructor
public class AdminUserApplicationController {
    private final IUserappService userappService;
    private final IUserService userService;
    private final AdminSuspensionService suspensionService;

    @GetMapping
    @Operation(summary = "Search BTN applications",
            description = "Searches primary key, public application ID, display name and installation ID. Results normally appear newest first. "
                    + "With banDays, results are sorted by ban count in that window.")
    @ApiResponse(responseCode = "200", description = "Page of applications with owner, suspension and activity details.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "banDays must be 1, 3, or 7 when supplied.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public PageResult<AdminApplicationView> list(
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.")
            @RequestParam(defaultValue = "1") long page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") long size,
            @Parameter(name = "keyword", in = ParameterIn.QUERY,
                description = "Partial match against the public application ID, display name or installation ID. "
                        + "Numeric keywords also match the exact application primary key.")
            @RequestParam(required = false) String keyword,
            @Parameter(name = "ownerId", in = ParameterIn.QUERY,
                description = "Numeric Sparkle user ID of the application owner.")
            @RequestParam(required = false) Long ownerId,
            @Parameter(name = "status", in = ParameterIn.QUERY,
                description = "Filter by active or banned. Omit for all applications.")
            @RequestParam(required = false) String status,
            @Parameter(name = "banDays", in = ParameterIn.QUERY,
                description = "Optional rolling window of 1, 3, or 7 days. The response includes the corresponding ban "
                        + "count as a decimal string.")
            @RequestParam(required = false) Integer banDays
    ) {
        if (banDays != null && banDays != 1 && banDays != 3 && banDays != 7) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a 1, 3 or 7 day window");
        }
        long safePage = Math.max(1, page);
        long safeSize = Math.min(100, Math.max(1, size));
        QueryWrapper<Userapp> wrapper = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String term = keyword.trim();
            Long id = Longs.tryParse(term);
            wrapper.and(condition -> condition
                    .like("app_id", term)
                    .or()
                    .like("comment", term)
                    .or()
                    .like("installation_id", term)
                    .or(id != null)
                    .eq(id != null, "id", id));
        }
        if (ownerId != null) {
            wrapper.eq("owner", ownerId);
        }
        if ("banned".equalsIgnoreCase(status)) {
            wrapper.apply(SuspensionStatus.SUSPENDED_SQL);
        } else if ("active".equalsIgnoreCase(status)) {
            wrapper.apply(SuspensionStatus.NOT_SUSPENDED_SQL);
        }
        Page<Userapp> result = new Page<>(safePage, safeSize);
        if (banDays == null) {
            wrapper.orderByDesc("created_at").orderByDesc("id");
            userappService.page(result, wrapper);
        } else {
            OffsetDateTime end = OffsetDateTime.now(ZoneOffset.UTC);
            userappService.pageByBanCount(result, wrapper, end.minusDays(banDays), end);
        }
        Map<Long, User> owners = loadOwners(result.getRecords());
        List<AdminApplicationView> records = result.getRecords().stream()
                .map(application -> toView(application, owners.get(application.getOwner())))
                .toList();
        return new PageResult<>(records, result.getCurrent(), result.getSize(), result.getTotal(), result.getPages());
    }

    @AuditWrite(module = APPLICATIONS, operation = CREATE, target = Target.APPLICATION)
    @PostMapping
    @Operation(summary = "Create a BTN application",
            description = "Creates a BTN application for an existing account and returns credentials for the client.")
    @ApiResponse(responseCode = "200", description = "Created application and its initial client credentials.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The owner or display name is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ApplicationCredentials create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "ownerId": 42,
                      "comment": "Home BTN client",
                      "btnBypass": false
                    }
                    """)))
            @RequestBody CreateApplicationRequest request,
            HttpServletRequest servletRequest
    ) {
        User owner = requireUser(request.ownerId());
        if (request.comment() == null || request.comment().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Application name is required");
        }
        if (request.comment().trim().length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Application name must not exceed 100 characters");
        }
        Userapp application = userappService.createUserAppForUser(
                owner.getId(),
                request.comment().trim(),
                InetAddress.ofLiteral(servletRequest.getRemoteAddr())
        );
        if (request.btnBypass() != null) {
            application.setBtnBypass(request.btnBypass());
            userappService.updateById(application);
            userappService.evictAuthCacheById(application.getId());
        }
        return new ApplicationCredentials(
                toView(application, owner),
                application.getAppId(),
                application.getAppSecret()
        );
    }

    @AuditWrite(module = APPLICATIONS, operation = UPDATE, target = Target.APPLICATION, targetVariable = "id")
    @PutMapping("/{id}")
    @Operation(summary = "Update a BTN application",
            description = "Updates the display name, owner, BTN Bypass setting, and optional suspension.")
    @ApiResponse(responseCode = "200", description = "Application details after the update.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The owner or display name is invalid. A suspension requires a reason of at most 500 "
            + "characters. An automatic restore time must be in the future.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The BTN application does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public AdminApplicationView update(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric BTN application ID from the administration listing.")
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "ownerId": 42,
                      "comment": "Home BTN client after migration",
                      "btnBypass": false
                    }
                    """)))
            @RequestBody UpdateApplicationRequest request
    ) throws BusinessException {
        Userapp application = requireApplication(id);
        if (request.comment() == null || request.comment().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Application name is required");
        }
        if (request.comment().trim().length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Application name must not exceed 100 characters");
        }
        User owner = requireUser(request.ownerId());
        application.setComment(request.comment().trim());
        application.setOwner(owner.getId());
        application.setBtnBypass(request.btnBypass());
        suspensionService.updateApplication(application, request.banned(), request.bannedReason(), request.unbanAt());
        return toView(application, owner);
    }

    @AuditWrite(module = APPLICATIONS, operation = UPDATE, target = Target.APPLICATION, targetVariable = "id")
    @PostMapping("/{id}/reset-secret")
    @Operation(summary = "Rotate a BTN application secret",
            description = "Replaces the application secret and returns the new secret in the response. Existing application "
                    + "clients must update their credential. Select the application with its numeric ID from GET "
                    + "/api/admin/userapps.")
    @ApiResponse(responseCode = "200", description = "Application details and its replacement secret.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "404", description = "The BTN application does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ApplicationCredentials resetSecret(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric BTN application ID from the administration listing.")
            @PathVariable long id
    ) {
        Userapp current = requireApplication(id);
        Userapp application = userappService.resetUserApplicationSecret(id);
        return new ApplicationCredentials(
                toView(application, userService.getById(current.getOwner())),
                application.getAppId(),
                application.getAppSecret()
        );
    }

    @AuditWrite(module = APPLICATIONS, operation = UPDATE, target = Target.APPLICATION, targetVariable = "id")
    @PostMapping("/{id}/ban")
    @Operation(summary = "Suspend or restore a BTN application",
            description = "Suspends the application and returns its effective status. Send banned=false to restore it.")
    @ApiResponse(responseCode = "200", description = "Application and its effective suspension status.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A suspension requires a reason of at most 500 characters. An automatic restore time must be in "
            + "the future.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The BTN application does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public AdminApplicationView ban(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric BTN application ID from the administration listing.")
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "banned": true,
                      "reason": "Duplicate application awaiting review."
                    }
                    """)))
            @RequestBody BanApplicationRequest request
    ) throws BusinessException {
        Userapp application = requireApplication(id);
        suspensionService.setApplicationSuspended(application, !Boolean.FALSE.equals(request.banned()),
                request.reason(), request.unbanAt());
        return toView(application, userService.getById(application.getOwner()));
    }

    @AuditWrite(module = APPLICATIONS, operation = DELETE, target = Target.APPLICATION, targetVariable = "id")
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a BTN application",
            description = "Deletes the BTN application addressed by its numeric row ID.")
    @ApiResponse(responseCode = "200", description = "Application deleted. Returns an empty body.", content = @Content)
    @ApiResponse(responseCode = "404", description = "The BTN application does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "Historical data still references the application, or the application could not be deleted.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void delete(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric BTN application ID from the administration listing.")
            @PathVariable long id
    ) {
        requireApplication(id);
        try {
            if (!userappService.deleteUserAppById(id)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Unable to delete this application");
            }
        } catch (RuntimeException exception) {
            if (exception instanceof ResponseStatusException responseStatusException) {
                throw responseStatusException;
            }
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This application is still referenced by historical data",
                    exception
            );
        }
    }

    private Map<Long, User> loadOwners(List<Userapp> applications) {
        List<Long> ownerIds = applications.stream().map(Userapp::getOwner).distinct().toList();
        Map<Long, User> owners = new HashMap<>();
        if (!ownerIds.isEmpty()) {
            userService.listByIds(ownerIds).forEach(owner -> owners.put(owner.getId(), owner));
        }
        return owners;
    }

    private Userapp requireApplication(long id) {
        Userapp application = userappService.getById(id);
        if (application == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found");
        }
        return application;
    }

    private User requireUser(Long id) {
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Owner is required");
        }
        User user = userService.getById(id);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Owner does not exist");
        }
        return user;
    }

    private AdminApplicationView toView(Userapp application, User owner) {
        boolean suspended = application.isSuspended();
        return new AdminApplicationView(
                application.getId(),
                application.getAppId(),
                application.getComment(),
                application.getOwner(),
                owner == null ? null : owner.getNickname(),
                owner == null ? null : owner.getEmail(),
                application.getCreatedAt(),
                application.getLastSeenAt(),
                suspended ? application.getBannedAt() : null,
                suspended ? application.getBannedReason() : null,
                suspended ? application.getUnbanAt() : null,
                application.getBtnBypass(),
                application.getInstallationId(),
                application.getLastUserAgent(),
                application.getBanCount() == null ? null : application.getBanCount().toString()
        );
    }

    public record CreateApplicationRequest(
            @Schema(description = "Numeric Sparkle user ID of an existing account.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            Long ownerId,
            @Schema(description = "Application display name after trimming.",
                    minLength = 1, maxLength = 100, requiredMode = Schema.RequiredMode.REQUIRED)
            String comment,
            @Schema(description = "Whether BTN Bypass applies to the new application.")
            Boolean btnBypass
    ) {
    }

    public record UpdateApplicationRequest(
            @Schema(description = "Numeric Sparkle user ID of the owner after the update.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            Long ownerId,
            @Schema(description = "Application display name after trimming.",
                    minLength = 1, maxLength = 100, requiredMode = Schema.RequiredMode.REQUIRED)
            String comment,
            @Schema(description = "Optional new suspension state. Omit to keep the current state.")
            Boolean banned,
            @Schema(description = "Audit reason when setting a new suspension.", maxLength = 500)
            String bannedReason,
            @Schema(description = "Optional future date-time for automatic restoration.")
            OffsetDateTime unbanAt,
            @Schema(description = "Whether BTN Bypass applies after the update.", requiredMode = Schema.RequiredMode.REQUIRED)
            Boolean btnBypass
    ) {
    }

    public record BanApplicationRequest(
            @Schema(description = "Audit reason required when suspending the application.", maxLength = 500)
            String reason,
            @Schema(description = "Optional future date-time for automatic restoration.")
            OffsetDateTime unbanAt,
            @Schema(description = "Use false to restore the application. True or omission suspends it.")
            Boolean banned
    ) {
    }
}
