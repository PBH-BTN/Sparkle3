package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.AnnouncementModels.AnnouncementInput;
import com.ghostchu.btn.sparkle.controller.admin.dto.AnnouncementModels.AnnouncementView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.AnnouncementService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONTENT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.CREATE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Notice administration")
@RequestMapping("/api/admin/notices")
@RequiredArgsConstructor
public class AdminAnnouncementController {
    private final AnnouncementService announcementService;

    @Operation(
            summary = "List notices",
            description = "Returns notices including enabled, scheduled and expired entries."
    )
    @ApiResponse(responseCode = "200", description = "Configured notices, including unpublished and expired entries.",
            useReturnTypeSchema = true)
    @GetMapping
    public List<AnnouncementView> list() {
        return announcementService.listAll();
    }

    @Operation(
            summary = "Create a notice",
            description = "Saves localized notice content, placement and display window. Set sendInbox to also send an "
                    + "inbox notification for an enabled notice."
    )
    @ApiResponse(responseCode = "200", description = "Stored notice and its display settings.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "A required localized title or body is missing, or the level, placement, ordering, or "
                    + "display window is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = CREATE, target = Target.ANNOUNCEMENT)
    @PostMapping
    public AnnouncementView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "level": "BLUE",
                      "placement": "GLOBAL_TOP",
                      "titleZh": "计划维护",
                      "titleEn": "Scheduled maintenance",
                      "contentZh": "维护期间部分功能可能暂时不可用。",
                      "contentEn": "Some features may be temporarily unavailable during maintenance.",
                      "enabled": true,
                      "dismissible": true,
                      "sortOrder": 20,
                      "sendInbox": false
                    }
                    """)))
            @RequestBody AnnouncementInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return announcementService.create(
                input,
                principal == null ? null : principal.getUserId()
        );
    }

    @Operation(
            summary = "Update a notice",
            description = "Saves localized notice content, placement and display window. Set sendInbox to also send an "
                    + "inbox notification for an enabled notice."
    )
    @ApiResponse(responseCode = "200", description = "Stored notice with the updated content and display settings.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "A required localized title or body is missing, or the level, placement, ordering, or "
                    + "display window is invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404",
            description = "The notice does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = UPDATE, target = Target.ANNOUNCEMENT, targetVariable = "id")
    @PutMapping("/{id}")
    public AnnouncementView update(
            @Parameter(description = "Numeric notice identifier.", required = true)
            @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "level": "GREEN",
                      "placement": "GLOBAL_TOP",
                      "titleZh": "维护完成",
                      "titleEn": "Maintenance complete",
                      "contentZh": "全部功能已恢复。",
                      "contentEn": "All features are available again.",
                      "enabled": true,
                      "dismissible": true,
                      "sortOrder": 20,
                      "sendInbox": false
                    }
                    """)))
            @RequestBody AnnouncementInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return announcementService.update(
                id,
                input,
                principal == null ? null : principal.getUserId()
        );
    }

    @Operation(
            summary = "Delete a notice",
            description = "Deletes the notice and removes it from future page loads. Previously sent inbox messages "
                    + "remain available."
    )
    @ApiResponse(responseCode = "200", description = "The notice was deleted.", content = @Content)
    @ApiResponse(responseCode = "404",
            description = "The notice does not exist.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = DELETE, target = Target.ANNOUNCEMENT, targetVariable = "id")
    @DeleteMapping("/{id}")
    public void delete(
            @Parameter(description = "Numeric notice identifier.", required = true)
            @PathVariable long id
    ) throws BusinessException {
        announcementService.delete(id);
    }
}
