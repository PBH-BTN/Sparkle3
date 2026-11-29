package com.ghostchu.btn.sparkle.controller.ui.clientdiscovery;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.dto.ClientDiscoveryDto;
import com.ghostchu.btn.sparkle.controller.ui.clientdiscovery.dto.ClientDiscoveryQueryDto;
import com.ghostchu.btn.sparkle.entity.ClientDiscovery;
import com.ghostchu.btn.sparkle.service.IClientDiscoveryService;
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
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;

/**
 * Client Discovery API Controller
 * RESTful API for querying client discovery data
 */
@RestController
@Tag(name = "Client discovery")
@RequestMapping("/api/clientdiscovery")
public class ClientDiscoveryApiController {

    @Autowired
    private IClientDiscoveryService clientDiscoveryService;

    /**
     * Query client discovery with filters and pagination
     */
    @AuditWrite(module = DATA, operation = IGNORE)
    @PostMapping("/query")
    @Operation(summary = "Search observed BitTorrent clients",
        description = "Searches submitter-observed BitTorrent client signatures by peer ID, client name, version and exact classification. Results default to newest observation first, with a maximum effective page size of 100.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The request body is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public ClientDiscoveryPageResponse queryClientDiscovery(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ClientDiscoveryQueryDto.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "peerClientName": "qBittorrent",
                          "size": 20,
                          "sortBy": "found_at",
                          "sortOrder": "desc"
                        }
                        """)
                    }))
            @RequestBody ClientDiscoveryQueryDto queryDto
    ) {
        // 限制页大小
        int pageSize = queryDto.getSize();
        if (pageSize > 100) {
            pageSize = 100;
        }
        if (pageSize < 1) {
            pageSize = 20;
        }

        // 创建分页对象
        Page<ClientDiscovery> pageObj = new Page<>(queryDto.getPage(), pageSize);

        // 查询数据
        IPage<ClientDiscovery> page = clientDiscoveryService.queryClientDiscovery(
                queryDto.getPeerId(),
                queryDto.getPeerClientName(),
                queryDto.getClientType(),
                queryDto.getClientSemver(),
                queryDto.getSortBy(),
                queryDto.getSortOrder(),
                pageObj
        );

        List<ClientDiscoveryDto> records = page.getRecords().stream()
                .map(ClientDiscoveryDto::new)
                .toList();

        return new ClientDiscoveryPageResponse(
                records,
                page.getCurrent(),
                page.getSize(),
                page.getTotal(),
                page.getPages()
        );
    }

    /**
     * Get dropdown options for filters
     */
    @GetMapping("/options")
    @Operation(summary = "List observed client types",
        description = "Returns distinct non-null client classifications in ascending order. Use a returned value as the exact clientType filter in POST /api/clientdiscovery/query.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    public FilterOptions getFilterOptions() {
        return new FilterOptions(
                clientDiscoveryService.getAllClientTypes()
        );
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class ClientDiscoveryPageResponse {
        @Schema(description = "Results on the current page.")
        private List<ClientDiscoveryDto> records;
        @Schema(description = "One-based page number returned by the server.")
        private long current;
        @Schema(description = "Maximum number of records on one page.")
        private long size;
        @Schema(description = "Total matching records across all pages.")
        private long total;
        @Schema(description = "Total number of available pages.")
        private long pages;
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class FilterOptions {
        @Schema(description = "Client Types.")
        private List<String> clientTypes;
    }
}
