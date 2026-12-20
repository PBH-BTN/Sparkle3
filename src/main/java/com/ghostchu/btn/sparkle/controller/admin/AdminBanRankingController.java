package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.BanRankingModels.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanRankingModels.Query;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.export.BanRankingExport;
import com.ghostchu.btn.sparkle.service.impl.BanRankingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.UUID;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.*;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target.EXPORT;

@RestController
@RequestMapping("/api/admin/ban-ranking")
@RequiredArgsConstructor
public class AdminBanRankingController {
    private final BanRankingService rankings;
    private final BanRankingExport export;

    @PostMapping("/query")
    @Operation(summary = "Rank banned /24 and /56 networks over the last 24 hours (admin only)")
    @AuditWrite(module = DATA, operation = IGNORE)
    public Page query(@RequestBody Query query) {
        return rankings.query(query);
    }

    @PostMapping("/export/{id}")
    @Operation(summary = "Download the full ranking snapshot (admin only)")
    @ApiResponse(responseCode = "200", content = @Content(mediaType = "application/zip",
            schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "410", description = "Snapshot expired")
    @AuditWrite(module = DATA, operation = EXECUTE, target = EXPORT, targetVariable = "id", independent = true)
    public void download(@Parameter(description = "Ranking snapshot ID") @PathVariable UUID id,
                         HttpServletResponse response) throws IOException {
        var snapshot = rankings.snapshot(id);
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename=ban-ranking-" + id + ".zip");
        export.write(snapshot, response.getOutputStream());
    }
}
