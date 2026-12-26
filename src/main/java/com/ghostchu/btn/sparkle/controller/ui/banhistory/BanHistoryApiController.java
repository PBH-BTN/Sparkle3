package com.ghostchu.btn.sparkle.controller.ui.banhistory;

import com.ghostchu.btn.sparkle.service.IpTagService;
import com.ghostchu.btn.sparkle.service.TorrentDetailsService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.ghostchu.btn.sparkle.controller.ui.banhistory.dto.BanHistoryQueryDto;
import com.ghostchu.btn.sparkle.controller.ui.banhistory.dto.BanHistoryResponseDto;
import com.ghostchu.btn.sparkle.entity.BanHistory;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.IBanHistoryService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.PeerGeoIpHydrationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;

/**
 * Ban History API Controller
 * RESTful API for querying ban history data
 */
@RestController
@Tag(name = "Ban history")
@RequestMapping("/api/banhistory")
public class BanHistoryApiController {

    @Autowired
    private IpTagService ipTags;
    @Autowired
    private TorrentDetailsService torrentDetails;

    @Autowired
    private IBanHistoryService banHistoryService;

    @Autowired(required = false)
    private PeerGeoIpHydrationService geoIpHydrationService;

    @Autowired(required = false)
    private IUserappService userappService;

    /**
     * Query ban history with filters and pagination
     */
    @AuditWrite(module = DATA, operation = IGNORE)
    @PostMapping("/query")
    @Operation(summary = "Search ban history",
        description = "Searches bans over the selected inclusive period, defaulting to the last seven days. The maximum range is three calendar months. The response includes the actual date bounds in appliedFilters. Without explicit filters, records are returned and total and pages are zero because the server skips counting.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Invalid filters or a reversed time range or one longer than three calendar months.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public BanHistoryPageResponse queryBanHistory(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = BanHistoryQueryDto.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "page": 1,
                          "peerIp": "192.0.2.0/24",
                          "size": 20,
                          "sortBy": "populate_time",
                          "sortOrder": "desc"
                        }
                        """)
                    }))
            @RequestBody BanHistoryQueryDto queryDto
    ) {
        var result = banHistoryService.queryBanHistory(queryDto);
        IPage<BanHistory> page = result.page();
        
        List<BanHistoryResponseDto> records = page.getRecords().stream()
                .map(record -> new BanHistoryResponseDto(
                        record,
                        queryDto.isStringifyLongs(),
                        geoIpHydrationService == null ? null : geoIpHydrationService.hydrate(record.getPeerGeoip(), record.getPeerIp())
                ))
                .toList();
        if (!records.isEmpty()) {
            torrentDetails.populate(records, BanHistoryResponseDto::getTorrentId, BanHistoryResponseDto::setTorrentDetails);
            var tags = ipTags.lookup(records.stream().map(BanHistoryResponseDto::getPeerIp).toList());
            records.forEach(record -> record.setIpTags(tags.getOrDefault(record.getPeerIp(), List.of())));
            if (userappService != null) {
                Set<Long> userappIds = records.stream()
                        .map(BanHistoryResponseDto::getUserappId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
                if (!userappIds.isEmpty()) {
                    Map<Long, Boolean> suspendedById = userappService.list(
                                    new QueryWrapper<Userapp>()
                                            .select("id", "banned_at", "unban_at")
                                            .in("id", userappIds))
                            .stream()
                            .collect(Collectors.toMap(Userapp::getId, Userapp::isSuspended, (left, right) -> left));
                    records.forEach(record -> {
                        if (record.getUserappId() != null) {
                            record.setUserappSuspended(suspendedById.getOrDefault(record.getUserappId(), false));
                        }
                    });
                }
            }
        }
        
        return new BanHistoryPageResponse(
                records,
                page.getCurrent(),
                page.getSize(),
                page.getTotal(),
                page.getPages(),
                result.appliedFilters()
        );
    }

    /**
     * Get dropdown options for filters
     */
    @GetMapping("/options")
    @Operation(summary = "List ban-history module filters",
        description = "Returns distinct non-null ban module names in ascending order. Use a returned value as the exact moduleName filter in POST /api/banhistory/query.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public FilterOptions getFilterOptions() {
        return new FilterOptions(
                banHistoryService.getDistinctModuleNames()
        );
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class BanHistoryPageResponse {
        @Schema(description = "Results on the current page.")
        private List<BanHistoryResponseDto> records;
        @Schema(description = "One-based page number returned by the server.")
        private long current;
        @Schema(description = "Maximum number of records on one page.")
        private long size;
        @Schema(description = "Total matching records across all pages.")
        private long total;
        @Schema(description = "Total number of available pages.")
        private long pages;
        @Schema(description = "Applied Filters.")
        private IBanHistoryService.TimeRange appliedFilters;
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class FilterOptions {
        @Schema(description = "Module Names.")
        private List<String> moduleNames;
    }
}
