package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.IClientDiscoveryService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;

@RestController
@RequiredArgsConstructor
public class AdminClientDiscoveryController {
    private final IClientDiscoveryService service;

    @Operation(summary = "清理 Unknown 客户端", description = "仅管理员和协管可删除所有名称以「Unknown [」开头的客户端发现记录。")
    @AuditWrite(module = DATA, operation = DELETE)
    @DeleteMapping("/api/admin/client-discovery/unknown")
    public CleanupResult deleteUnknown(@Parameter(hidden = true) @AuthenticationPrincipal SparkleUserDetails principal) {
        return new CleanupResult(service.deleteUnknown(principal.getUserId()));
    }

    public record CleanupResult(@Schema(description = "删除的记录数") int deleted) {}
}
