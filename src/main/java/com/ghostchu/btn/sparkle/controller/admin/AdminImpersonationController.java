package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.ImpersonationActionResponse;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.SessionImpersonationService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.USERS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;

@RestController
@Tag(name = "Administrator impersonation")
@RequestMapping("/api/admin/impersonation")
@RequiredArgsConstructor
public class AdminImpersonationController {
    private final SessionImpersonationService impersonationService;

    @AuditWrite(module = USERS, operation = EXECUTE, target = Target.USER)
    @PostMapping("/start/{uid}")
    @Operation(
            summary = "Switch current browser session to another user",
            description = "Allows an administrator (not a moderator) to switch the active browser session to the target user. Requires a browser login session."
    )
    @ApiResponse(responseCode = "200", description = "Session switched to the target user.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Cannot switch to self or while already switched.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "403", description = "Administrator access required.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "Target user not found.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ImpersonationActionResponse start(
            @Parameter(name = "uid", in = ParameterIn.PATH, description = "Target Sparkle account ID.",
                    required = true, schema = @Schema(type = "integer", format = "int64"))
            @PathVariable("uid") long uid,
            @AuthenticationPrincipal SparkleUserDetails principal,
            HttpServletRequest request
    ) throws BusinessException {
        impersonationService.start(uid, principal, request);
        return new ImpersonationActionResponse(true, String.valueOf(uid));
    }
}
