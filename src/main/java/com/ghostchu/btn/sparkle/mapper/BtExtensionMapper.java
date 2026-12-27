package com.ghostchu.btn.sparkle.mapper;

import com.ghostchu.btn.sparkle.controller.ui.dto.BtExtensionModels.Point;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface BtExtensionMapper {
    record Metadata(String identifier, String hash, String name, long size, String tags) {}

    record ExtensionCount(String name, long count) {}

    String classifiedTags(@Param("id") long id);

    List<String> enrich(@Param("items") List<Metadata> items);

    void collect(@Param("hour") long hour);

    List<Long> missing(@Param("hour") long hour);

    void receive(@Param("hour") long hour, @Param("id") String id, @Param("items") List<ExtensionCount> items);

    List<Point> trend(@Param("start") long start, @Param("end") long end,
                      @Param("width") int width, @Param("useAggregate") boolean useAggregate);

    @Select("""
            SELECT COUNT(*) = 1
            FROM pg_catalog.pg_class relation
            JOIN pg_catalog.pg_namespace namespace ON namespace.oid = relation.relnamespace
            WHERE namespace.nspname = 'public'
              AND relation.relname = 'bt_extension_hourly_agg'
              AND has_table_privilege(relation.oid, 'SELECT')
            """)
    Boolean aggregateAvailable();

    void expire(@Param("before") long before);
}
