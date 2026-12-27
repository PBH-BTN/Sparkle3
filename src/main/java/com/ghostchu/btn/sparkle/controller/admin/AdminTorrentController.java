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
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/torrents")
@RequiredArgsConstructor
public class AdminTorrentController {
    private final AdminTorrentService service;

    @GetMapping
    public Page list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) Boolean privateTorrent,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(keyword, tag, privateTorrent, page, size);
    }

    @PutMapping("/{id}")
    @AuditWrite(module = Module.CONTENT, operation = Operation.UPDATE, target = Target.NONE)
    public Item update(@PathVariable long id, @RequestBody UpdateRequest request) throws BusinessException {
        return service.update(id, request);
    }
}
