package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.NavigationModels.NavigationItemInput;
import com.ghostchu.btn.sparkle.controller.admin.dto.NavigationModels.NavigationItemView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.NavigationService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
@RequestMapping("/api/admin/navigation")
@RequiredArgsConstructor
public class AdminNavigationController {
    private final NavigationService navigationService;

    @GetMapping
    @Operation(summary = "List navigation entries",
            description = "Returns the navigation configuration for staff, including entries hidden on the public site.")
    @ApiResponse(responseCode = "200", description = "Built-in and custom navigation entries in display order.",
            useReturnTypeSchema = true)
    public List<NavigationItemView> list() {
        return navigationService.listAdmin();
    }

    @AuditWrite(module = CONTENT, operation = CREATE)
    @PostMapping
    @Operation(summary = "Create a custom navigation entry",
            description = "Adds a custom navigation entry.")
    @ApiResponse(responseCode = "200", description = "Created custom entry.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A localized label, navigation destination, icon or sort order is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public NavigationItemView create(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "labelZh": "使用指南",
                      "labelEn": "User guide",
                      "href": "https://docs.example.invalid/",
                      "icon": "link",
                      "sortOrder": 80,
                      "enabled": true,
                      "openInNewTab": true
                    }
                    """)))
            @RequestBody NavigationItemInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return navigationService.create(
                input,
                principal == null ? null : principal.getUserId()
        );
    }

    @AuditWrite(module = CONTENT, operation = UPDATE)
    @PutMapping("/{id}")
    @Operation(summary = "Update a navigation entry",
            description = "Updates the selected custom navigation entry or the settings for a built-in entry.")
    @ApiResponse(responseCode = "200", description = "Updated navigation entry with its effective target.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A localized label, navigation destination, icon or sort order is invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The navigation item does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public NavigationItemView update(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Navigation item identifier from the navigation listing.")
            @PathVariable String id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "labelZh": "帮助中心",
                      "labelEn": "Help center",
                      "href": "https://docs.example.invalid/help/",
                      "icon": "link",
                      "sortOrder": 85,
                      "enabled": true,
                      "openInNewTab": true
                    }
                    """)))
            @RequestBody NavigationItemInput input,
            @AuthenticationPrincipal SparkleUserDetails principal
    ) throws BusinessException {
        return navigationService.update(
                id,
                input,
                principal == null ? null : principal.getUserId()
        );
    }

    @AuditWrite(module = CONTENT, operation = DELETE)
    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a custom navigation entry",
            description = "Removes a custom navigation entry.")
    @ApiResponse(responseCode = "200", description = "Entry removed. Returns an empty body.", content = @Content)
    @ApiResponse(responseCode = "400", description = "Built-in navigation entries cannot be deleted.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The navigation item does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public void delete(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Navigation item identifier from the navigation listing.")
            @PathVariable String id
    ) throws BusinessException {
        navigationService.delete(id);
    }
}
