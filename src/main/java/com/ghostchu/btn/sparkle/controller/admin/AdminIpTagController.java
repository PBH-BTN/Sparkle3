package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.IpTagModels.*;
import com.ghostchu.btn.sparkle.service.IpTagService;
import com.ghostchu.btn.sparkle.service.IpTagRefreshListener;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import com.ghostchu.btn.sparkle.security.AdminAccessInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONFIGURATION;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.*;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target.RULE;

@RestController
@RequestMapping("/api/admin/ip-tags")
@RequiredArgsConstructor
public class AdminIpTagController {
    private final IpTagService service;
    private final IpTagRefreshListener refreshes;

    @GetMapping
    @Operation(summary = "List IP tags", description = "Returns 100 tags per page with rule counts, last update times and subscription status.")
    public TagList list(
            @Parameter(description = "Page number starting at 1") @RequestParam(defaultValue = "1") int page) {
        return service.list(page, refreshes.activeIds());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read a tag", description = "Returns manual addresses, subscription summaries and edit version.")
    public TagDetail detail(
            @Parameter(description = "Tag ID") @PathVariable long id) {
        return service.detail(id);
    }

    @PostMapping
    @Operation(summary = "Create an IP tag", description = "Creates a named tag with optional initial IP addresses or CIDRs.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = CREATE, target = RULE)
    public void create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TagEdit.class),
                            examples = @ExampleObject(name = "create", value = """
                                    {"name":"Example","color":"#165DFF","networks":["192.0.2.1","2001:db8::/56"]}
                                    """)))
            @RequestBody TagEdit request,
            @Parameter(hidden = true) @RequestAttribute(AdminAccessInterceptor.ADMINISTRATOR) boolean administrator) {
        boolean hasNewSubscriptions = (request.subscriptionUrls() != null && !request.subscriptionUrls().isEmpty())
                || (request.subscriptionAsns() != null && !request.subscriptionAsns().isEmpty());
        if (!administrator && hasNewSubscriptions) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN);
        }
        service.save(null, request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace an IP tag", description = "Replaces metadata, manual members and selected sources if the revision still matches.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = RULE, targetVariable = "id")
    public void replace(
            @Parameter(description = "Tag ID") @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TagEdit.class),
                            examples = @ExampleObject(name = "replace", value = """
                                    {"name":"Example","color":"#165DFF","networks":["192.0.2.1","2001:db8::/56"],"revision":1}
                                    """)))
            @RequestBody TagEdit request) {
        service.save(id, request);
    }

    @PostMapping("/{id}/refresh")
    @Operation(summary = "Refresh one IP tag", description = "Administrators can request an asynchronous refresh of this tag's subscriptions.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "202", description = "Refresh queued")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Tag missing or has no subscriptions")
    @ResponseStatus(org.springframework.http.HttpStatus.ACCEPTED)
    @AuditWrite(module = CONFIGURATION, operation = EXECUTE, target = RULE, targetVariable = "id", submitted = true)
    public void refresh(@Parameter(description = "Tag ID") @PathVariable long id) {
        service.refresh(id);
    }

    @PostMapping("/{id}/members")
    @Operation(summary = "Quick tag addresses", description = "Appends IPv4 and IPv6 addresses or subnets, skipping duplicate members.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = RULE, targetVariable = "id")
    public void append(
            @Parameter(description = "Tag ID") @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = Members.class),
                            examples = @ExampleObject(name = "append", value = """
                                    {"networks":["192.0.2.1","2001:db8::/56"]}
                                    """)))
            @RequestBody Members request) {
        service.append(id, request.networks());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an IP tag", description = "Removes the tag and all members if the revision still matches.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = DELETE, target = RULE, targetVariable = "id")
    public void delete(
            @Parameter(description = "Tag ID") @PathVariable long id,
            @Parameter(description = "Current edit version") @RequestParam long revision) {
        service.delete(id, revision);
    }
}
