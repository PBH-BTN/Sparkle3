package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminTorrentModels.Row;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface AdminTorrentMapper {
    List<Row> search(@Param("keyword") String keyword,
                     @Param("tag") String tag,
                     @Param("privateTorrent") Boolean privateTorrent,
                     @Param("limit") int limit,
                     @Param("offset") long offset);

    long count(@Param("keyword") String keyword,
               @Param("tag") String tag,
               @Param("privateTorrent") Boolean privateTorrent);

    Row findById(@Param("id") long id);

    int updateTorrent(@Param("id") long id,
                      @Param("torrentName") String torrentName,
                      @Param("size") Long size,
                      @Param("privateTorrent") Boolean privateTorrent);

    void upsertTags(@Param("torrentId") long torrentId, @Param("tagsJson") String tagsJson);

    void deleteTags(@Param("torrentId") long torrentId);
}
