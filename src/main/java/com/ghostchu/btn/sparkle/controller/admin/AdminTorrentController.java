package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminTorrentModels.Item;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminTorrentModels.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminTorrentModels.UpdateRequest;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.AdminTorrentService;
import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/torrents")
@RequiredArgsConstructor
public class AdminTorrentController {
    private final AdminTorrentService service;

    @GetMapping
    @io.swagger.v3.oas.annotations.Operation(
            summary = "List torrents (admin only)",
            description = "Returns a paginated list of torrents with decrypted names and associated classification tags."
    )
    @ApiResponse(responseCode = "200", description = "Paginated torrent list", useReturnTypeSchema = true)
    public Page listTorrents(
            @Parameter(description = "Search keyword matching ID, name, identifier or info hash")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "Filter by exact classification tag")
            @RequestParam(required = false) String tag,
            @Parameter(description = "Filter by private torrent flag")
            @RequestParam(required = false) Boolean privateTorrent,
            @Parameter(description = "One-based page number")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "Page size from 1 to 100")
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(keyword, tag, privateTorrent, page, size);
    }

    @PutMapping("/{id}")
    @AuditWrite(module = Module.CONTENT, operation = Operation.UPDATE, target = Target.NONE)
    @io.swagger.v3.oas.annotations.Operation(
            summary = "Update torrent metadata and tags (admin only)",
            description = "Updates torrent name (encrypted at rest), size, private flag, and classification tags, then evicts the Redis cache entry."
    )
    @ApiResponse(responseCode = "200", description = "Updated torrent record", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Invalid torrent fields or tags")
    @ApiResponse(responseCode = "404", description = "Torrent not found")
    public Item updateTorrent(
            @Parameter(description = "Torrent ID") @PathVariable long id,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Updated torrent fields and tags",
                    required = true,
                    content = @Content(
                            mediaType = "application/json",
                            schema = @Schema(implementation = UpdateRequest.class),
                            examples = @ExampleObject(name = "request", value = """
                                    {"torrentName":"sample.mkv","size":1048576,"privateTorrent":false,"tags":["Video"]}
                                    """)
                    )
            )
            @RequestBody UpdateRequest request
    ) throws BusinessException {
        return service.update(id, request);
    }
}
