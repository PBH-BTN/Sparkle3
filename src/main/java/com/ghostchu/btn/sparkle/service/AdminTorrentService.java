package com.ghostchu.btn.sparkle.service;

import com.ghostchu.btn.sparkle.constants.RedisKeyConstant;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminTorrentModels.Item;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminTorrentModels.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminTorrentModels.Row;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminTorrentModels.UpdateRequest;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.mapper.AdminTorrentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminTorrentService {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final AdminTorrentMapper mapper;
    private final BtClassifierService classifierService;
    private final TorrentNameCryptoService crypto;
    private final RedisTemplate<String, Object> redis;

    public Page list(String keyword, String tag, Boolean privateTorrent, int page, int size) {
        int current = Math.max(1, page);
        int pageSize = Math.min(100, Math.max(1, size));
        String kw = keyword == null ? null : keyword.strip();
        String t = tag == null ? null : tag.strip();
        long offset = (long) (current - 1) * pageSize;
        List<Item> records = mapper.search(kw, t, privateTorrent, pageSize, offset).stream()
                .map(this::toItem)
                .toList();
        long total = mapper.count(kw, t, privateTorrent);
        List<String> availableTags = availableTags();
        return new Page(records, current, pageSize, total, availableTags);
    }

    @Transactional(rollbackFor = Exception.class)
    public Item update(long id, UpdateRequest request) throws BusinessException {
        Row existing = mapper.findById(id);
        if (existing == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Torrent not found");
        }
        String name = request.torrentName() == null ? null : request.torrentName().strip();
        if (name != null && name.isEmpty()) {
            name = null;
        }
        if (name != null && (name.length() > 1024 || name.indexOf(0) >= 0)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Invalid torrent name");
        }
        Long size = request.size();
        if (size != null && size < 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Torrent size must be non-negative");
        }
        List<String> normalizedTags = normalizeTags(request.tags());
        mapper.updateTorrent(id, crypto.encrypt(name), size, request.privateTorrent());
        if (normalizedTags.isEmpty()) {
            mapper.deleteTags(id);
        } else {
            mapper.upsertTags(id, JSON.writeValueAsString(normalizedTags));
        }
        if (existing.torrentIdentifier() != null) {
            redis.delete(RedisKeyConstant.TORRENT_META_PREFIX.getKey() + existing.torrentIdentifier());
        }
        return toItem(mapper.findById(id));
    }

    private List<String> normalizeTags(List<String> tags) throws BusinessException {
        if (tags == null || tags.isEmpty()) {
            return List.of();
        }
        var result = new LinkedHashSet<String>();
        for (String raw : tags) {
            if (raw == null) continue;
            String tag = raw.strip();
            if (tag.isEmpty()) continue;
            if (tag.length() > 40 || tag.chars().anyMatch(Character::isISOControl)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Invalid tag: " + tag);
            }
            result.add(tag);
        }
        if (result.size() > 64) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Too many tags (max 64)");
        }
        return List.copyOf(result);
    }

    private List<String> availableTags() {
        try {
            return classifierService.read().tags();
        } catch (BusinessException e) {
            return List.of();
        }
    }

    private Item toItem(Row row) {
        List<String> tags = row.tagsJson() == null
                ? List.of()
                : List.of(JSON.readValue(row.tagsJson(), String[].class));
        return new Item(
                row.id(),
                row.torrentIdentifier(),
                row.infoHash(),
                crypto.decrypt(row.torrentName()),
                row.size(),
                row.privateTorrent(),
                row.lastSeenAt(),
                tags
        );
    }
}
