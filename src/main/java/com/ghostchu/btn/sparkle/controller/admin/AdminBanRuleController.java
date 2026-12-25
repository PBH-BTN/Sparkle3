package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.BanRuleModels.*;
import com.ghostchu.btn.sparkle.service.BanRuleService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.*;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target.RULE;

@RestController
@RequestMapping("/api/admin/ban-ranking/rules")
@RequiredArgsConstructor
public class AdminBanRuleController {
    private static final String SAMPLE = """
            {"networks":["192.0.2.0/24","2001:db8::/56"]}
            """;
    private final BanRuleService service;

    @PostMapping("/coverage")
    @Operation(summary = "Look up deny rules for ranked networks",
            description = "Returns manual IP deny rule choices and the manual or generated rules covering each entire subnet.")
    @AuditWrite(module = CONFIGURATION, operation = IGNORE)
    public Coverage coverage(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = Networks.class),
                            examples = @ExampleObject(name = "networks", value = SAMPLE)))
            @RequestBody Networks request) {
        return service.coverage(request.networks());
    }

    @PostMapping
    @Operation(summary = "Create a manual IP deny rule from the ranking",
            description = "Creates a single category with one entry per distinct canonical IPv4 (/8–/32) or IPv6 (/32–/128) CIDR. Both time bounds are optional.")
    @AuditWrite(module = CONFIGURATION, operation = CREATE, target = RULE)
    public Added create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = NewRule.class),
                            examples = @ExampleObject(name = "newRule", value = """
                                    {"category":"Example","networks":["192.0.2.0/24"]}
                                    """)))
            @RequestBody NewRule request) {
        return service.create(request);
    }

    @PostMapping("/{id}")
    @Operation(summary = "Append ranked networks to a manual IP deny rule",
            description = "Locks the selected manual IP deny rule and skips networks already covered by it. Existing time bounds are preserved.")
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = RULE, targetVariable = "id")
    public Added append(@Parameter(description = "Existing IP deny rule ID") @PathVariable long id,
                        @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                                content = @Content(mediaType = "application/json", schema = @Schema(implementation = Networks.class),
                                        examples = @ExampleObject(name = "append", value = SAMPLE)))
                        @RequestBody Networks request) {
        return service.append(id, request.networks());
    }
}
