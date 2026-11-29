package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Query;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.audit.OperationAuditStore;
import com.ghostchu.btn.sparkle.wrapper.StdResp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
public class AdminOperationAuditController {
    private final OperationAuditStore audit;

    @GetMapping
    @Operation(summary = "Search operation audit logs",
            description = "Administrator only. Results are ordered newest first and restricted to the last 30 days. "
                    + "Identities removed after account deletion cannot be searched.")
    @ApiResponse(responseCode = "200", description = "Page of matching audit events.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "A filter or pagination value is invalid.")
    @ApiResponse(responseCode = "401", description = "Authentication is required.")
    @ApiResponse(responseCode = "403", description = "Administrator access is required.")
    public Page search(@ParameterObject @ModelAttribute Query filters) throws BusinessException {
        int page = filters.page() == null ? 1 : filters.page();
        int size = filters.size() == null ? 25 : filters.size();
        if (page < 1 || size < 1 || size > 100 || (filters.actorId() != null && filters.actorId() <= 0)
                || (filters.targetId() != null && filters.targetId().length() > 128)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Invalid audit filters");
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime to = filters.to() == null ? now : filters.to();
        OffsetDateTime from = filters.from() == null ? (to.isAfter(now) ? now : to).minusDays(7) : filters.from();
        if (!from.isBefore(to)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "The start time must precede the end time");
        }

        OffsetDateTime cutoff = now.minusDays(30);
        return audit.search(filters, from.isBefore(cutoff) ? cutoff : from, to.isAfter(now) ? now : to, page, size);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<StdResp<Void>> invalidFilters() {
        return ResponseEntity.badRequest().body(new StdResp<>(false, "Invalid audit filters", null));
    }
}
