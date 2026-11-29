package com.ghostchu.btn.sparkle.controller.ui;

import com.ghostchu.btn.sparkle.controller.admin.dto.AnnouncementModels.PublicAnnouncementView;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.AnnouncementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Tag(name = "Announcement")
@RequestMapping("/api/ui/notices")
@RequiredArgsConstructor
public class AnnouncementApiController {
    private final AnnouncementService announcementService;

    @GetMapping
    @Operation(summary = "List active announcements",
        description = "Lists the currently effective public notices for GLOBAL_TOP or HOME_HERO, with bilingual content and a flag indicating whether the browser may dismiss each notice.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The specified placement is unsupported.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public List<PublicAnnouncementView> list(
            @Parameter(name = "placement", in = ParameterIn.QUERY,
                description = "Use GLOBAL_TOP for the site-wide banner or HOME_HERO for the home page banner. Missing or blank input defaults to GLOBAL_TOP.",
                schema = @Schema(type = "string", defaultValue = "GLOBAL_TOP", allowableValues = {"GLOBAL_TOP", "HOME_HERO"}))
            @RequestParam(required = false) String placement
    ) throws BusinessException {
        return announcementService.listActive(placement);
    }
}
