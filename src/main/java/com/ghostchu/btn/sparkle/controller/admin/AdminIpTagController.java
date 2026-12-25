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
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
            @Parameter(description = "Page number starting at 1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "Optional category filter: omit for all, 0 for uncategorized, or category ID") @RequestParam(required = false) Long categoryId) {
        return service.list(page, categoryId, refreshes.activeIds());
    }

    @GetMapping("/categories")
    @Operation(summary = "List IP tag categories", description = "Returns all IP tag categories with their tag counts.")
    public java.util.List<TagCategory> listCategories() {
        return service.listCategories();
    }

    @GetMapping("/providers")
    @Operation(summary = "List read-only IP tag providers", description = "Returns metadata for read-only IP tag providers supplied by installed plugins. These tags cannot be modified or deleted in standard tag management.")
    public java.util.List<ReadOnlyTagProviderInfo> listReadOnlyProviders() {
        return service.listReadOnlyProviders();
    }

    @PostMapping("/categories")
    @Operation(summary = "Create an IP tag category", description = "Creates a new category with an optional icon.")
    @AuditWrite(module = CONFIGURATION, operation = CREATE, target = RULE)
    public TagCategory createCategory(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TagCategoryEdit.class),
                            examples = @ExampleObject(name = "createCategory", value = """
                                    {"name":"ISP","icon":"icon-cloud"}
                                    """)))
            @RequestBody TagCategoryEdit request) {
        return service.createCategory(request);
    }

    @PutMapping("/categories/{id}")
    @Operation(summary = "Update an IP tag category", description = "Updates category name and icon.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = RULE, targetVariable = "id")
    public void updateCategory(
            @Parameter(description = "Category ID") @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TagCategoryEdit.class),
                            examples = @ExampleObject(name = "updateCategory", value = """
                                    {"name":"ISP","icon":"icon-cloud"}
                                    """)))
            @RequestBody TagCategoryEdit request) {
        service.updateCategory(id, request);
    }

    @DeleteMapping("/categories/{id}")
    @Operation(summary = "Delete an IP tag category", description = "Deletes a category and moves its tags to uncategorized.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = DELETE, target = RULE, targetVariable = "id")
    public void deleteCategory(@Parameter(description = "Category ID") @PathVariable long id) {
        service.deleteCategory(id);
    }

    @PostMapping("/batch/move")
    @Operation(summary = "Batch move IP tags to a category", description = "Moves selected tags to the target category or uncategorized.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = RULE)
    public void batchMove(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = BatchMove.class),
                            examples = @ExampleObject(name = "batchMove", value = """
                                    {"ids":[1,2],"categoryId":3}
                                    """)))
            @RequestBody BatchMove request) {
        service.batchMove(request);
    }

    @PostMapping("/batch/delete")
    @Operation(summary = "Batch delete IP tags", description = "Deletes selected tags and their members.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = DELETE, target = RULE)
    public void batchDelete(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = BatchDelete.class),
                            examples = @ExampleObject(name = "batchDelete", value = """
                                    {"ids":[1,2]}
                                    """)))
            @RequestBody BatchDelete request) {
        service.batchDelete(request);
    }

    @GetMapping("/submissions")
    @Operation(summary = "List user IP tag submissions", description = "Returns user-submitted IP taggings for moderation review.")
    public UserTagSubmissionList listSubmissions(
            @Parameter(description = "Page number starting at 1") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "Optional status filter: PENDING, APPROVED, REJECTED, or ALL") @RequestParam(defaultValue = "PENDING") String status) {
        return service.listSubmissions(page, status);
    }

    @PostMapping("/submissions/approve")
    @Operation(summary = "Approve user IP tag submissions", description = "Approves selected user taggings and any associated pending new tags.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = RULE)
    public void approveSubmissions(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SubmissionReview.class),
                            examples = @ExampleObject(name = "approveSubmissions", value = """
                                    {"ids":[10,11]}
                                    """)))
            @RequestBody SubmissionReview request,
            @AuthenticationPrincipal SparkleUserDetails principal) {
        service.approveSubmissions(request == null ? null : request.ids(), principal == null ? null : principal.getUserId());
    }

    @PostMapping("/submissions/reject")
    @Operation(summary = "Reject user IP tag submissions", description = "Rejects selected pending user taggings.")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    @AuditWrite(module = CONFIGURATION, operation = DELETE, target = RULE)
    public void rejectSubmissions(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = SubmissionReview.class),
                            examples = @ExampleObject(name = "rejectSubmissions", value = """
                                    {"ids":[10,11]}
                                    """)))
            @RequestBody SubmissionReview request,
            @AuthenticationPrincipal SparkleUserDetails principal) {
        service.rejectSubmissions(request == null ? null : request.ids(), principal == null ? null : principal.getUserId());
    }

    @GetMapping("/settings")
    @Operation(summary = "Read IP tagging settings", description = "Returns auto-approval threshold and user tag expiration settings.")
    public TagSettings getSettings() {
        return service.getSettings();
    }

    @PutMapping("/settings")
    @Operation(summary = "Update IP tagging settings", description = "Updates auto-approval threshold and user tag expiration in milliseconds.")
    @AuditWrite(module = CONFIGURATION, operation = UPDATE, target = RULE)
    public TagSettings updateSettings(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TagSettings.class),
                            examples = @ExampleObject(name = "updateSettings", value = """
                                    {"autoApproveThreshold":3,"userTagExpireMs":0}
                                    """)))
            @RequestBody TagSettings request,
            @AuthenticationPrincipal SparkleUserDetails principal) throws com.ghostchu.btn.sparkle.exception.BusinessException {
        return service.updateSettings(request, principal == null ? null : principal.getUserId());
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
