package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.UiModels.ImpersonationActionResponse;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.SessionImpersonationService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.USERS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;

@RestController
@Tag(name = "Homepage and session")
@RequestMapping("/api/ui/impersonation")
@RequiredArgsConstructor
public class ImpersonationUiController {
    private final SessionImpersonationService impersonationService;

    @AuditWrite(module = USERS, operation = EXECUTE, target = Target.USER)
    @PostMapping("/stop")
    @Operation(
            summary = "Switch back to the original administrator account",
            description = "Restores the original administrator session when currently viewing the site as another user."
    )
    @ApiResponse(responseCode = "200", description = "Original administrator session restored.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Current session is not switched to another account.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ImpersonationActionResponse stop(HttpServletRequest request) throws BusinessException {
        impersonationService.stop(request);
        return new ImpersonationActionResponse(false, null);
    }
}
