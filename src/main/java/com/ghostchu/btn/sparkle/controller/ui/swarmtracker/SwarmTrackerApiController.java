package com.ghostchu.btn.sparkle.controller.ui.swarmtracker;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerDto;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerQueryDto;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.service.ISwarmTrackerService;
import com.ghostchu.btn.sparkle.service.ITorrentService;
import com.ghostchu.btn.sparkle.util.InfoHashUtil;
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

import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.List;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.DATA;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.IGNORE;

/**
 * Swarm Tracker API Controller
 * RESTful API for querying swarm tracker data
 */
@RestController
@Tag(name = "Swarm Tracker")
@RequestMapping("/api/swarmtracker")
public class SwarmTrackerApiController {

    @Autowired
    private ISwarmTrackerService swarmTrackerService;

    @Autowired
    private ITorrentService torrentService;

    /**
     * Query swarm tracker with filters and pagination
     */
    @AuditWrite(module = DATA, operation = IGNORE)
    @PostMapping("/query")
    @Operation(summary = "Search swarm observations",
        description = "Searches reported observations by torrent, peer, traffic, progress and time filters. An unknown info hash yields an empty page. Without explicit filters the server skips counting, so total and pages are zero even when records are returned.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The request body is missing or invalid.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public SwarmTrackerPageResponse querySwarmTracker(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = SwarmTrackerQueryDto.class),
                    examples = {
                        @ExampleObject(name = "request", value = """
                        {
                          "fromPeerTraffic": 1048576,
                          "page": 1,
                          "peerIp": "2001:db8::/32",
                          "size": 20,
                          "sortBy": "last_time_seen",
                          "sortOrder": "desc"
                        }
                        """)
                    }))
            @RequestBody SwarmTrackerQueryDto queryDto
    ) {
        // 限制页大小
        int pageSize = queryDto.getSize();
        if (pageSize > 100) {
            pageSize = 100;
        }
        if (pageSize < 1) {
            pageSize = 100;
        }

        // 处理 InfoHash 到 torrentId 的转换
        Long torrentId = null;
        if (queryDto.getInfoHash() != null && !queryDto.getInfoHash().isBlank()) {
            String torrentIdentifier = InfoHashUtil.getHashedIdentifier(queryDto.getInfoHash());
            var torrent = torrentService.getTorrentByTorrentIdentifier(torrentIdentifier);
            if (torrent == null) {
                return new SwarmTrackerPageResponse(List.of(), queryDto.getPage(), pageSize, 0, 0);
            }
            torrentId = torrent.getId();
        }

        // 解析时间
        OffsetDateTime firstTimeSeenAfterDate = null;
        if (queryDto.getFirstTimeSeenAfter() != null && !queryDto.getFirstTimeSeenAfter().isBlank()) {
            try {
                firstTimeSeenAfterDate = OffsetDateTime.parse(queryDto.getFirstTimeSeenAfter());
            } catch (Exception e) {
                // 如果解析失败，保持为 null
            }
        }

        OffsetDateTime lastTimeSeenAfterDate = null;
        if (queryDto.getLastTimeSeenAfter() != null && !queryDto.getLastTimeSeenAfter().isBlank()) {
            try {
                lastTimeSeenAfterDate = OffsetDateTime.parse(queryDto.getLastTimeSeenAfter());
            } catch (Exception e) {
                // 如果解析失败，保持为 null
            }
        }

        // 创建分页对象
        Page<SwarmTracker> pageObj = new Page<>(queryDto.getPage(), pageSize);

        // 查询数据 - peerIp 直接传递字符串，支持 CIDR
        IPage<SwarmTracker> page = swarmTrackerService.querySwarmTracker(
                torrentId,
                queryDto.getPeerIp(),
                queryDto.getPeerPort(),
                queryDto.getPeerId(),
                queryDto.getPeerClientName(),
                queryDto.getPeerProgress(),
                queryDto.getFromPeerTraffic(),
                queryDto.getToPeerTraffic(),
                queryDto.getFlags(),
                firstTimeSeenAfterDate,
                lastTimeSeenAfterDate,
                queryDto.getUserProgress(),
                queryDto.getSortBy(),
                queryDto.getSortOrder(),
                pageObj
        );

        List<SwarmTrackerDto> records = page.getRecords().stream()
                .map(SwarmTrackerDto::new)
                .toList();

        return new SwarmTrackerPageResponse(
                records,
                page.getCurrent(),
                page.getSize(),
                page.getTotal(),
                page.getPages()
        );
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class SwarmTrackerPageResponse {
        @Schema(description = "Results on the current page.")
        private List<SwarmTrackerDto> records;
        @Schema(description = "One-based page number returned by the server.")
        private long current;
        @Schema(description = "Maximum number of records on one page.")
        private long size;
        @Schema(description = "Total matching records across all pages.")
        private long total;
        @Schema(description = "Total number of available pages.")
        private long pages;
    }
}
