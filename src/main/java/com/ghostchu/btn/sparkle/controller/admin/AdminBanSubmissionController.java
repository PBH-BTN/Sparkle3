package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanSubmissionModels.AppRank;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanSubmissionModels.ClearResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.BanSubmissionModels.Event;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.BanSubmissionGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.DELETE;

@RestController
@Tag(name = "Ban replay administration")
@RequestMapping("/api/admin/ban-submissions")
@RequiredArgsConstructor
@Slf4j
public class AdminBanSubmissionController {
    private final BanSubmissionGuard guard;

    @Operation(
            summary = "List ban replay events",
            description = "Lists events detected by the BTN ban replay guard, with optional application, event type, "
                    + "status, and time filters."
    )
    @ApiResponse(responseCode = "200", description = "Page of ban replay events and current status.",
            useReturnTypeSchema = true)
    @GetMapping
    public PageResult<Event> list(
            @Parameter(description = "One-based page number.")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Numeric BTN application ID from the administration listing.")
            @RequestParam(required = false) Long appId,
            @Parameter(description = "Use replay for replayed submissions or repeated for detected repeated targets. Omit "
                    + "for either kind.")
            @RequestParam(required = false) String kind,
            @Parameter(description = "Optional current event status. Supported values are blocking, observing, quiet, and "
                    + "replayed.")
            @RequestParam(required = false) String status,
            @Parameter(description = "Inclusive last-seen lower bound. The server clamps it to the current replay window.")
            @RequestParam(required = false) OffsetDateTime since,
            @Parameter(description = "Inclusive last-seen upper bound.")
            @RequestParam(required = false) OffsetDateTime until
    ) {
        return guard.events(page, size, appId, kind, status, since, until);
    }

    @Operation(
            summary = "Clear recorded ban submissions",
            description = "Clears recorded replay events and returns the number removed."
    )
    @ApiResponse(responseCode = "200", description = "Number of recorded replay events removed.",
            useReturnTypeSchema = true)
    @AuditWrite(module = DATA, operation = DELETE)
    @DeleteMapping
    public ClearResult clear(@AuthenticationPrincipal SparkleUserDetails principal) {
        int deleted = guard.clearEvents();
        log.info("Admin {} cleared {} duplicate ban submission events", principal.getUserId(), deleted);
        return new ClearResult(deleted);
    }

    @Operation(
            summary = "Rank applications by ban replays",
            description = "Ranks applications by replay event counts within the current replay lookback window."
    )
    @ApiResponse(responseCode = "200", description = "Applications ordered by replay events within the current window.",
            useReturnTypeSchema = true)
    @GetMapping("/ranking")
    public List<AppRank> rankApplications() {
        return guard.rankApplications();
    }
}
