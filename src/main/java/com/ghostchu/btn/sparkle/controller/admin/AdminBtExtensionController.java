package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.BtExtensionSettings;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.BtExtensionService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.INTEGRATIONS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/bt-extensions")
@RequiredArgsConstructor
public class AdminBtExtensionController {
    private final BtExtensionService service;

    @GetMapping
    @Operation(summary = "Read BT extension settings without node tokens (admin only)",
            description = "Returns collection policy and registered origins. Stored tokens are omitted.")
    @ApiResponse(responseCode = "200", description = "Settings", useReturnTypeSchema = true)
    public BtExtensionSettings read() {
        return service.read();
    }

    @PutMapping
    @AuditWrite(module = INTEGRATIONS, operation = UPDATE, target = Target.SETTINGS)
    @Operation(summary = "Replace BT extension settings and node list (admin only)",
            description = "Omitting a node removes it. Blank tokens retain credentials only for unchanged origins.")
    @ApiResponse(responseCode = "200", description = "Saved settings without tokens", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Invalid collection settings")
    public BtExtensionSettings save(@Parameter(hidden = true) @AuthenticationPrincipal SparkleUserDetails principal,
                                    @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Collection settings", required = true,
                                            content = @Content(mediaType = "application/json", schema = @Schema(implementation = BtExtensionSettings.class),
                                                    examples = @ExampleObject(name = "request", value = """
                                                            {"visible":true,"enabled":true,"catalog":true,"minutes":5,"seconds":10,"trackers":[],"nodes":[]}
                                                            """)))
                                    @RequestBody BtExtensionSettings settings) throws BusinessException {
        service.save(settings, principal.getUserId());
        return service.read();
    }
}
