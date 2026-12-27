package com.ghostchu.btn.sparkle.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ghostchu.btn.sparkle.controller.ui.dto.TorrentDetails;
import com.ghostchu.btn.sparkle.entity.Torrent;
import com.ghostchu.btn.sparkle.mapper.TorrentMapper;
import com.ghostchu.btn.sparkle.security.SwarmVisibility;
import com.ghostchu.btn.sparkle.entity.Userapp;
import java.util.ArrayList;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class TorrentDetailsService {
    private final TorrentMapper mapper;
    private final SwarmVisibility visibility;

    // Only enrich rows already selected by the caller's visibility rules.
    public <T> void populate(List<T> records, Function<T, ?> torrentId, BiConsumer<T, TorrentDetails> setter) {
        populate(records, torrentId, setter, null);
    }

    public <T> void populate(List<T> records, Function<T, ?> torrentId, BiConsumer<T, TorrentDetails> setter,
                             Userapp app) {
        var ids = records.stream().map(torrentId).filter(Objects::nonNull)
                // Legacy IP results encode a missing torrent as the literal "null".
                .map(Object::toString).filter(id -> !"null".equals(id))
                .map(Long::valueOf).distinct().toList();
        if (ids.isEmpty()) return;

        boolean includeTags = app == null ? visibility.currentViewer() : visibility.applicationViewer(app);
        var tags = new HashMap<Long, List<String>>();
        if (includeTags) {
            for (var row : mapper.findTags(ids)) {
                tags.computeIfAbsent(row.torrentId(), ignored -> new ArrayList<>()).add(row.tag());
            }
        }
        var details = new HashMap<String, TorrentDetails>();
        for (var torrent : mapper.selectList(new QueryWrapper<Torrent>()
                .select("id", "torrent_identifier", "size").in("id", ids))) {
            details.put(torrent.getId().toString(), new TorrentDetails(
                    torrent.getTorrentIdentifier(), Objects.toString(torrent.getSize(), null),
                    includeTags ? tags.getOrDefault(torrent.getId(), List.of()) : null));
        }
        records.forEach(row -> setter.accept(row, details.get(Objects.toString(torrentId.apply(row), null))));
    }
}
