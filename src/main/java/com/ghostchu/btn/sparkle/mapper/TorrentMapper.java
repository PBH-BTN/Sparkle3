package com.ghostchu.btn.sparkle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ghostchu.btn.sparkle.entity.Torrent;
import com.ghostchu.btn.sparkle.service.dto.UniversalCountDto;
import org.apache.ibatis.annotations.Param;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * <p>
 * Mapper 接口
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
public interface TorrentMapper extends BaseMapper<Torrent> {
    record TagRow(long torrentId, String tag) {}

    List<TagRow> findTags(@Param("ids") List<Long> ids);

    @Nullable
    Torrent findTorrentByIdentifier(@NotNull String identifier);

    @NotNull
    List<Torrent> findTorrentsByIdentifiers(@Param("identifiers") @NotNull List<String> identifiers);

    @NotNull
    Torrent upsert(@NotNull Torrent torrent);

    @NotNull
    List<Torrent> batchUpsert(@Param("torrents") @NotNull List<Torrent> torrents);

    UniversalCountDto countTimeStatistics(@Param("now") OffsetDateTime now);
}
