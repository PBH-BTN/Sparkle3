package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.RuleSummary;
import com.ghostchu.btn.sparkle.entity.Rule;
import com.ghostchu.btn.sparkle.service.IRuleService;
import com.ghostchu.btn.sparkle.service.btnability.RuleSnapshotCache;
import org.springframework.beans.factory.annotation.Autowired;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@RequestMapping("/api/admin/rules")
@RequiredArgsConstructor
public class AdminRuleController {
    private static final Set<String> RULE_TYPES = Set.of(
            "ip_denylist",
            "ip_tag",
            "ip_tag_allowlist",
            "ip_tag_permissivelist",
            "ip_permissivelist",
            "peer_id",
            "client_name",
            "port",
            "script"
    );

    private final IRuleService ruleService;
    @Autowired(required = false)
    private RuleSnapshotCache ruleSnapshotCache;

    @GetMapping
    @Operation(summary = "Search manual BTN rules",
            description = "Searches rule categories and content. Results are sorted by descending rule ID.")
    @ApiResponse(responseCode = "200", description = "Page of rules sorted by descending identifier.",
            useReturnTypeSchema = true)
    public PageResult<Rule> list(
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.")
            @RequestParam(defaultValue = "1") long page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") long size,
            @Parameter(name = "keyword", in = ParameterIn.QUERY,
                description = "Partial match against the category or rule content.")
            @RequestParam(required = false) String keyword,
            @Parameter(name = "type", in = ParameterIn.QUERY,
                description = "Supported rule types are ip_denylist, ip_tag, ip_tag_allowlist, ip_tag_permissivelist, ip_permissivelist, peer_id, client_name, port, and script.")
            @RequestParam(required = false) String type
    ) {
        long safePage = Math.max(1, page);
        long safeSize = Math.min(100, Math.max(1, size));
        QueryWrapper<Rule> wrapper = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            String term = keyword.trim();
            wrapper.and(condition -> condition
                    .like("category", term)
                    .or()
                    .like("content", term));
        }
        if (type != null && !type.isBlank()) {
            wrapper.eq("type", type.trim());
        }
        wrapper.orderByDesc("id");
        Page<Rule> result = ruleService.page(new Page<>(safePage, safeSize), wrapper);
        ruleService.resolveTagNames(result.getRecords());
        return new PageResult<>(result.getRecords(), result.getCurrent(), result.getSize(), result.getTotal(), result.getPages());
    }

    @GetMapping("/summary")
    @Operation(summary = "Summarize manual BTN rules",
            description = "Returns a rule count for each supported type.")
    @ApiResponse(responseCode = "200", description = "Stored rule count for each supported manual rule type.",
            useReturnTypeSchema = true)
    public List<RuleSummary> summary() {
        return RULE_TYPES.stream()
                .map(type -> new RuleSummary(type, ruleService.count(new QueryWrapper<Rule>().eq("type", type))))
                .toList();
    }

    @GetMapping("/generated-content")
    @Operation(summary = "Download the generated manual IP list",
            description = "Each address or CIDR is preceded by its category or tag name comment.")
    @ApiResponse(responseCode = "200", description = "Generated manual IP list as plain text.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string"),
                    examples = @ExampleObject(value = "# [Sparkle3 手动规则] Documentation ranges\n192.0.2.0/24")))
    @ApiResponse(responseCode = "400", description = "The requested generated rule type is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public String generatedDenyList(
            @Parameter(name = "type", in = ParameterIn.QUERY,
                    description = "Manual IP rule type to preview. Use ip_denylist, ip_allowlist or ip_permissivelist for a list, or ip_tag, ip_tag_allowlist or ip_tag_permissivelist for tags only.")
            @RequestParam(defaultValue = "ip_denylist") String type
    ) {
        if (!IRuleService.TAG_TYPES.containsKey(type) && !IRuleService.isTagType(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported generated rule type");
        }
        return ruleService.manualIpList(type);
    }

    @AuditWrite(module = CONFIGURATION, operation = CREATE, target = Target.RULE)
    @PostMapping
    @Operation(summary = "Create a manual BTN rule",
            description = "Saves a categorized manual BTN rule. Category and content are trimmed. Omit both time bounds for a permanent rule.")
    @ApiResponse(responseCode = "200", description = "Saved manual rule.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The rule type is unsupported, or the category or content is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public Rule create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "type": "ip_denylist",
                      "category": "Documentation ranges",
                      "content": "192.0.2.0/24"
                    }
                    """)))
            @RequestBody RuleRequest request
    ) {
        validate(request);
        Rule rule = new Rule()
                .setType(request.type())
                .setCategory(request.category().trim())
                .setContent(request.content().trim())
                .setStartsAt(request.startsAt())
                .setEndsAt(request.endsAt());
        validateTag(rule);
        ruleService.save(rule);
        if (ruleSnapshotCache != null) ruleSnapshotCache.evictAll();
        return rule;
    }

    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = Target.RULE, targetVariable = "id")
    @PutMapping("/{id}")
    @Operation(summary = "Update a manual BTN rule",
            description = "Saves a categorized manual BTN rule. Category and content are trimmed. Omit both time bounds for a permanent rule.")
    @ApiResponse(responseCode = "200", description = "Updated manual rule.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The rule type is unsupported, or the category or content is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The manual rule does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public Rule update(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric manual BTN rule ID.")
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "type": "client_name",
                      "category": "Client identifier rules",
                      "content": "ExampleAuditClient"
                    }
                    """)))
            @RequestBody RuleRequest request
    ) {
        Rule rule = requireRule(id);
        validate(request);
        rule.setType(request.type())
                .setCategory(request.category().trim())
                .setContent(request.content().trim())
                .setStartsAt(request.startsAt())
                .setEndsAt(request.endsAt());
        validateTag(rule);
        ruleService.updateById(rule);
        if (ruleSnapshotCache != null) ruleSnapshotCache.evictAll();
        return rule;
    }

    @AuditWrite(module = CONFIGURATION, operation = DELETE, target = Target.RULE, targetVariable = "id")
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a manual BTN rule",
            description = "Removes a stored manual BTN rule by numeric ID. Subsequent ruleset generation uses the remaining "
                    + "rules.")
    @ApiResponse(responseCode = "200", description = "Rule deleted. Returns an empty body.", content = @Content)
    @ApiResponse(responseCode = "404", description = "The manual rule does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void delete(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Numeric manual BTN rule ID.")
            @PathVariable long id
    ) {
        requireRule(id);
        ruleService.removeById(id);
        if (ruleSnapshotCache != null) ruleSnapshotCache.evictAll();
    }

    private void validateTag(Rule rule) {
        if (!IRuleService.isTagType(rule.getType())) return;
        String id = rule.getContent();
        if (!id.matches("[1-9][0-9]{0,18}") || (id.length() == 19 && id.compareTo(Long.toString(Long.MAX_VALUE)) > 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid IP tag");
        }
        ruleService.resolveTagNames(List.of(rule));
        if (rule.getTagName() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown IP tag");
    }

    private void validate(RuleRequest request) {
        IRuleService.validateWindow(request.startsAt(), request.endsAt());
        if (request.type() == null || !RULE_TYPES.contains(request.type())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported rule type");
        }
        if (request.category() == null || request.category().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rule category is required");
        }
        if (request.category().trim().length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rule category must not exceed 255 characters");
        }
        if (request.content() == null || request.content().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rule content is required");
        }
    }

    private Rule requireRule(long id) {
        Rule rule = ruleService.getById(id);
        if (rule == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Rule not found");
        }
        return rule;
    }

    public record RuleRequest(
            @Schema(description = "Type of manual BTN rule.", requiredMode = Schema.RequiredMode.REQUIRED,
                    allowableValues = {"ip_denylist", "ip_tag", "ip_tag_allowlist", "ip_tag_permissivelist", "ip_permissivelist", "peer_id", "client_name", "port", "script"})
            String type,
            @Schema(description = "Rule category displayed in generated rules.",
                    requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1, maxLength = 255)
            String category,
            @Schema(description = "For IP tag rules, supply the decimal tag ID. Other rule types use non-blank rule text.",
                    requiredMode = Schema.RequiredMode.REQUIRED, minLength = 1)
            String content,
            @Schema(description = "Inclusive start, null for immediate activation.") OffsetDateTime startsAt,
            @Schema(description = "Exclusive end, null for no expiration.") OffsetDateTime endsAt
    ) {
    }
}
