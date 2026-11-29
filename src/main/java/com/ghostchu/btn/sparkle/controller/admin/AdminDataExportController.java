package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.DataExportModels.Settings;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.export.DataExportSettings;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Data export administration")
@RequestMapping("/api/admin/exports")
@RequiredArgsConstructor
public class AdminDataExportController {
    private final DataExportSettings settings;

    @Operation(
            summary = "Read export limits and instructions",
            description = "Returns export limits, retention, download speed, storage pool limits and localized "
                    + "instructions."
    )
    @ApiResponse(responseCode = "200", description = "Effective data export configuration.",
            useReturnTypeSchema = true)
    @GetMapping
    public Settings settings() {
        return settings.get();
    }

    @Operation(
            summary = "Update export limits and instructions",
            description = "Updates data export limits and instructions. Supply all numeric limits as positive integers."
    )
    @ApiResponse(responseCode = "200", description = "Effective data export configuration after saving changes.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "One or more export limits or localized prompts are invalid.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = DATA, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping
    public Settings update(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "maxRows": 1000000,
                      "maxFileMiB": 15360,
                      "retentionHours": 72,
                      "downloadMbps": 300,
                      "dailySlots": 5,
                      "poolMiB": 102400,
                      "promptZh": "请在导出完成后的三天内下载存档。",
                      "promptEn": "Download the archive within three days after the export completes."
                    }
                    """)))
            @RequestBody Settings request,
            @AuthenticationPrincipal SparkleUserDetails principal
    )
            throws BusinessException {
        settings.update(request, principal == null ? null : principal.getUserId());
        return settings.get();
    }
}
