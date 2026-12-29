package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.ui.dto.FooterModels.FooterConfigView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.FooterConfigService;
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
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.CONTENT;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.UPDATE;

@RestController
@Tag(name = "Footer configuration")
@RequestMapping("/api/admin/footer-config")
@RequiredArgsConstructor
public class AdminFooterController {
    private final FooterConfigService footerConfigService;

    @Operation(
            summary = "Read footer configuration",
            description = "Returns localized footer text, link columns, visibility settings, metric controls, legacy "
                    + "support buttons and composable right sidebar blocks."
    )
    @ApiResponse(responseCode = "200", description = "Localized footer content, link columns, controls, support buttons and right sidebar blocks.",
            useReturnTypeSchema = true)
    @GetMapping
    public FooterConfigView get() {
        return footerConfigService.get();
    }

    @Operation(
            summary = "Update footer configuration",
            description = "Saves footer content and visibility settings. Supply an empty rightSidebarBlocks list to hide "
                    + "all right sidebar blocks."
    )
    @ApiResponse(responseCode = "200", description = "Normalized saved footer configuration.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400",
            description = "Footer content exceeds its bounds or contains an invalid link, label, support button, or right sidebar block.",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(ref = "#/components/schemas/ApiError")))
    @AuditWrite(module = CONTENT, operation = UPDATE, target = Target.SETTINGS)
    @PutMapping
    public FooterConfigView update(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    required = true,
                    content = @Content(mediaType = "application/json",
                            examples = @ExampleObject(name = "request", summary = "Example request", value = """
                    {
                      "disclaimerZh": "本站发布供研究使用的汇总统计。",
                      "disclaimerEn": "This site publishes aggregate statistics for research.",
                      "disclaimerAudience": "AUTHENTICATED",
                      "icp": "",
                      "icpAudience": "AUTHENTICATED",
                      "columns": [
                        {
                          "titleZh": "项目",
                          "titleEn": "Project",
                          "links": [
                            {
                              "labelZh": "文档",
                              "labelEn": "Documentation",
                              "href": "https://docs.example.invalid/sparkle"
                            }
                          ]
                        }
                      ],
                      "columnsAudience": "AUTHENTICATED",
                      "timeAudience": "AUTHENTICATED",
                      "loginAudience": "ADMIN",
                      "buildInfoAudience": "MODERATOR",
                      "performanceMetrics": [
                        {
                          "key": "httpRps",
                          "enabled": true,
                          "audience": "ADMIN"
                        }
                      ],
                      "supportButtons": [
                        {
                          "labelZh": "支持本项目",
                          "labelEn": "Support this project",
                          "href": "https://support.example.invalid/sparkle",
                          "iconUrl": "/images/support.svg"
                        }
                      ],
                      "rightSidebarBlocks": [
                        {
                          "type": "BADGE",
                          "badgePreset": "afdian",
                          "iconUrl": "",
                          "labelZh": "在爱发电支持我们",
                          "labelEn": "Support us on Afdian",
                          "href": "https://ifdian.net/a/Ghost_chu",
                          "items": []
                        },
                        {
                          "type": "ICON_ROW",
                          "badgePreset": "",
                          "iconUrl": "",
                          "labelZh": "",
                          "labelEn": "",
                          "href": "",
                          "items": [
                            {
                              "icon": "github",
                              "iconUrl": "",
                              "labelZh": "GitHub",
                              "labelEn": "GitHub",
                              "href": "https://github.com/PBH-BTN"
                            }
                          ]
                        },
                        {
                          "type": "TEXT",
                          "badgePreset": "",
                          "iconUrl": "",
                          "labelZh": "欢迎加入社区",
                          "labelEn": "Join our community",
                          "href": "",
                          "items": []
                        }
                      ]
                    }
                    """)))
            @RequestBody FooterConfigView config,
            @AuthenticationPrincipal SparkleUserDetails principal
    )
            throws BusinessException {
        return footerConfigService.update(
                config,
                principal == null ? null : principal.getUserId()
        );
    }
}
