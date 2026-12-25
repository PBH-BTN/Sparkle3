package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.BanRankingModels.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanRankingModels.Query;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.service.export.BanRankingExport;
import com.ghostchu.btn.sparkle.service.impl.BanRankingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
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
@RequestMapping({"/api/admin/ban-ranking", "/api/ui/ban-ladder"})
@RequiredArgsConstructor
public class AdminBanRankingController {
    private final BanRankingService rankings;
    private final BanRankingExport export;

    @PostMapping("/query")
    @Operation(summary = "Rank banned networks over the last 24 hours",
            description = "Filters records before aggregating by the configured IPv4 and IPv6 prefix lengths. Matching queries reuse a 15-minute snapshot unless refresh is true. "
                    + "For subsequent pages send the snapshot ID without filters.")
    @AuditWrite(module = DATA, operation = IGNORE)
    public Page query(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = Query.class),
                            examples = @ExampleObject(name = "allModules", value = """
                                    {"filters":{"modules":[],"peerIp":"192.0.2.0/24"},"page":1,"size":25}
                                    """)))
            @RequestBody Query query) {
        return rankings.query(query);
    }

    @PostMapping("/export/{id}")
    @Operation(summary = "Download the full ranking snapshot",
            description = "Downloads all matching networks from the specified snapshot in a ZIP containing one UTF-8 CSV. "
                    + "Run the query again if the snapshot expired.")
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
