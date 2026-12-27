package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.controller.ui.dto.BtExtensionModels.Point;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface BtExtensionMapper {
    record Metadata(String identifier, String hash, String name, long size, String tags) {}

    String classifiedTags(@Param("id") long id);

    List<String> enrich(@Param("items") List<Metadata> items);

    void collect(@Param("hour") long hour);

    List<Long> missing(@Param("hour") long hour);

    void receive(@Param("hour") long hour, @Param("id") String id, @Param("counts") String counts);

    List<Point> trend(@Param("start") long start, @Param("end") long end, @Param("width") int width);

    void expire(@Param("before") long before);
}
