package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.ui.dto.RulePreviewModels.RulePreviewResponse;
import com.ghostchu.btn.sparkle.service.RulePreviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Rule Preview")
@RequestMapping("/api/ui/rules")
@RequiredArgsConstructor
public class RulePreviewController {
    private final RulePreviewService rulePreviewService;

    @GetMapping("/preview")
    @Operation(summary = "Preview generated BTN IP rules",
        description = "Returns the current BTN IP rule preview and summary counts as published by the server.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public RulePreviewResponse preview() {
        return rulePreviewService.preview();
    }
}
