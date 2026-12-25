package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface HomepageBanTrendMapper {
    List<DailyModuleCount> selectDailyModuleCounts(
            @Param("startAt") OffsetDateTime startAt,
            @Param("endAt") OffsetDateTime endAt,
            @Param("useAggregate") boolean useAggregate
    );

    @Select("""
            SELECT COUNT(*) = 1
            FROM pg_catalog.pg_class relation
            JOIN pg_catalog.pg_namespace namespace ON namespace.oid = relation.relnamespace
            WHERE namespace.nspname = 'public'
              AND relation.relname = 'dashboard_ban_daily_module'
              AND has_table_privilege(relation.oid, 'SELECT')
            """)
    Boolean aggregateAvailable();

    record DailyModuleCount(LocalDate day, String moduleName, long count) { }
}
