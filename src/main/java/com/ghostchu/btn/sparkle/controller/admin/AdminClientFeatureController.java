package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.ClientFeatureModels.Rules;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.ClientFeatureService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target.SETTINGS;

@RestController
@RequestMapping("/api/admin/client-features")
@RequiredArgsConstructor
public class AdminClientFeatureController {
    private final ClientFeatureService service;

    @GetMapping
    @Operation(summary = "List client features (administrator or moderator)",
            description = "Returns the current revision and all identification groups, including shared requirements.")
    public Rules list() {
        return service.read();
    }

    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = SETTINGS)
    @PutMapping
    @Operation(summary = "Replace client features (administrator or moderator)", description = "Returns 409 for a stale revision.")
    public Rules save(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = Rules.class),
                            examples = @ExampleObject(name = "request", value = """
                                    {"revision":1,"rules":[{"client":"KTorrent","mode":"AZ","feature":"KT",
                                      "group":0,"matchAll":false,"requiredPeer":"","requiredName":"KTorrent"}]}
                                    """)))
            @RequestBody Rules rules,
            @Parameter(hidden = true) @AuthenticationPrincipal SparkleUserDetails actor) throws BusinessException {
        return service.save(rules, actor.getUserId());
    }
}
