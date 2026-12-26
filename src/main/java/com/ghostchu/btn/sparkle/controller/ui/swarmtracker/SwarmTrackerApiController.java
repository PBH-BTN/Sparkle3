package com.ghostchu.btn.sparkle.controller.ui.swarmtracker;

import com.ghostchu.btn.sparkle.service.IpTagService;
import com.ghostchu.btn.sparkle.service.TorrentDetailsService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerDto;
import com.ghostchu.btn.sparkle.controller.ui.swarmtracker.dto.SwarmTrackerQueryDto;
import com.ghostchu.btn.sparkle.entity.SwarmTracker;
import com.ghostchu.btn.sparkle.entity.Userapp;
import com.ghostchu.btn.sparkle.service.ISwarmTrackerService;
import com.ghostchu.btn.sparkle.service.ITorrentService;
import com.ghostchu.btn.sparkle.service.IUserappService;
import com.ghostchu.btn.sparkle.service.PeerGeoIpHydrationService;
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

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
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
    private IpTagService ipTags;
    @Autowired
    private TorrentDetailsService torrentDetails;

    @Autowired
    private ISwarmTrackerService swarmTrackerService;

    @Autowired
    private ITorrentService torrentService;

    @Autowired(required = false)
    private PeerGeoIpHydrationService geoIpHydrationService;

    @Autowired(required = false)
    private IUserappService userappService;

    /**
     * Query swarm tracker with filters and pagination
     */
    @AuditWrite(module = DATA, operation = IGNORE)
    @PostMapping("/query")
    @Operation(summary = "Search swarm observations",
        description = "Only administrators and moderators can see swarm data from private torrents. Searches reported observations by torrent, peer, traffic, progress and time filters. An unknown info hash yields an empty page. Without explicit filters the server skips counting, so total and pages are zero even when records are returned.")
    @ApiResponse(responseCode = "200", description = "OK",
        useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Invalid IP address, GeoIP filter, port, torrent ID, byte count, progress, observation window or matching mode.",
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
            String torrentIdentifier = InfoHashUtil.getHashedIdentifier(queryDto.getInfoHash().strip());
            var torrent = torrentService.getTorrentByTorrentIdentifier(torrentIdentifier);
            if (torrent == null) {
                return new SwarmTrackerPageResponse(List.of(), Math.max(1, queryDto.getPage()), pageSize, 0, 0);
            }
            torrentId = torrent.getId();
        }

        Page<SwarmTracker> pageObj = new Page<>(Math.max(1, queryDto.getPage()), pageSize);
        IPage<SwarmTracker> page = swarmTrackerService.querySwarmTracker(queryDto, torrentId, pageObj);

        List<SwarmTrackerDto> records = page.getRecords().stream()
                .map(record -> new SwarmTrackerDto(
                        record,
                        queryDto.isStringifyLongs(),
                        geoIpHydrationService == null ? null : geoIpHydrationService.hydrate(record.getPeerGeoip(), record.getPeerIp())
                ))
                .toList();
        if (!records.isEmpty()) {
            torrentDetails.populate(records, SwarmTrackerDto::getTorrentId, SwarmTrackerDto::setTorrentDetails);
            var tags = ipTags.lookup(records.stream().map(SwarmTrackerDto::getPeerIp).toList());
            records.forEach(record -> record.setIpTags(tags.getOrDefault(record.getPeerIp(), List.of())));
            if (userappService != null) {
                Set<Long> userappIds = records.stream()
                        .map(SwarmTrackerDto::getUserappId)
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
