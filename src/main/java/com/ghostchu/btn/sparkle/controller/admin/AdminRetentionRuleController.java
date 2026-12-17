package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.RetentionRuleView;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.SaveRetentionRuleRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.RetentionRuleModels.TargetType;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.retention.DataRetentionRuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Reported data retention rules")
@RequestMapping("/api/admin/retention-rules")
@RequiredArgsConstructor
public class AdminRetentionRuleController {
    private final DataRetentionRuleService ruleService;

    @Operation(
            summary = "List custom data retention rules",
            description = "Lists custom filter-based retention rules for ban history and swarm tracker records. Requires administrator access."
    )
    @ApiResponse(responseCode = "200", description = "Ordered list of custom retention rules.", useReturnTypeSchema = true)
    @GetMapping
    public List<RetentionRuleView> list(
            @Parameter(description = "Optional dataset filter (BAN_HISTORY or SWARM_TRACKER).")
            @RequestParam(required = false) TargetType targetType
    ) {
        return ruleService.list(targetType);
    }

    @Operation(
            summary = "Create a custom data retention rule",
            description = "Creates a new filter-based retention rule for ban history or swarm tracker records."
    )
    @ApiResponse(responseCode = "200", description = "Created retention rule.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Rule fields or filter expression are invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = CREATE, target = Target.SETTINGS)
    @PostMapping
    public RetentionRuleView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Create ban history retention rule", value = """
                    {
                      "targetType": "BAN_HISTORY",
                      "name": "Shorten noisy client bans",
                      "enabled": true,
                      "priority": 10,
                      "retentionMs": 604800000,
                      "filterExpression": {
                        "type": "GROUP",
                        "operator": "AND",
                        "children": [
                          {
                            "type": "CONDITION",
                            "field": "peer_client_name",
                            "operator": "CONTAINS",
                            "value": "Xunlei",
                            "caseSensitive": false
                          }
                        ]
                      }
                    }
                    """)))
            @RequestBody SaveRetentionRuleRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return ruleService.create(request, principal == null ? null : principal.getUserId());
    }

    @Operation(
            summary = "Update a custom data retention rule",
            description = "Updates an existing filter-based retention rule."
    )
    @ApiResponse(responseCode = "200", description = "Updated retention rule.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Rule fields or filter expression are invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The retention rule does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping("/{id}")
    public RetentionRuleView update(
            @Parameter(description = "Retention rule identifier.", required = true)
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Update swarm retention rule", value = """
                    {
                      "targetType": "SWARM_TRACKER",
                      "name": "Drop idle zero-traffic peers early",
                      "enabled": true,
                      "priority": 5,
                      "retentionMs": 86400000,
                      "filterExpression": {
                        "type": "GROUP",
                        "operator": "AND",
                        "children": [
                          {
                            "type": "CONDITION",
                            "field": "to_peer_traffic",
                            "operator": "EQUALS",
                            "value": "0"
                          },
                          {
                            "type": "CONDITION",
                            "field": "from_peer_traffic",
                            "operator": "EQUALS",
                            "value": "0"
                          }
                        ]
                      }
                    }
                    """)))
            @RequestBody SaveRetentionRuleRequest request,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return ruleService.update(id, request, principal == null ? null : principal.getUserId());
    }

    @Operation(
            summary = "Delete a custom data retention rule",
            description = "Deletes an existing custom retention rule."
    )
    @ApiResponse(responseCode = "200", description = "Retention rule deleted.")
    @ApiResponse(responseCode = "404", description = "The retention rule does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONFIGURATION, operation = DELETE, target = Target.SETTINGS)
    @DeleteMapping("/{id}")
    public void delete(
            @Parameter(description = "Retention rule identifier.", required = true)
            @PathVariable long id
    ) throws BusinessException {
        ruleService.delete(id);
    }
}
