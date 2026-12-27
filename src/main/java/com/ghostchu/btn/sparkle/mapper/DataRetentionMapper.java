package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.jetbrains.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface DataRetentionMapper {
    record RetentionRuleRow(
            long id,
            String targetType,
            String name,
            boolean enabled,
            int priority,
            long retentionMs,
            @Nullable String filterExpression,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
    }

    record HypertableChunkRow(
            String chunkSchema,
            String chunkName,
            OffsetDateTime rangeStart,
            OffsetDateTime rangeEnd,
            boolean compressed
    ) {
    }

    List<RetentionRuleRow> listRules(@Param("targetType") @Nullable String targetType);

    List<RetentionRuleRow> listEnabledRules(@Param("targetType") String targetType);

    RetentionRuleRow insertRule(
            @Param("targetType") String targetType,
            @Param("name") String name,
            @Param("enabled") boolean enabled,
            @Param("priority") int priority,
            @Param("retentionMs") long retentionMs,
            @Param("filterExpression") String filterExpression,
            @Param("createdAt") OffsetDateTime createdAt,
            @Param("updatedAt") OffsetDateTime updatedAt,
            @Param("updatedBy") @Nullable Long updatedBy
    );

    @Nullable RetentionRuleRow updateRule(
            @Param("id") long id,
            @Param("targetType") String targetType,
            @Param("name") String name,
            @Param("enabled") boolean enabled,
            @Param("priority") int priority,
            @Param("retentionMs") long retentionMs,
            @Param("filterExpression") String filterExpression,
            @Param("updatedAt") OffsetDateTime updatedAt,
            @Param("updatedBy") @Nullable Long updatedBy
    );

    int deleteRule(@Param("id") long id);

    @Nullable String decompressChunk(@Param("qualifiedChunk") String qualifiedChunk);

    @Nullable String compressChunk(@Param("qualifiedChunk") String qualifiedChunk);

    List<String> dropBanHistoryChunksBefore(@Param("cutoff") OffsetDateTime cutoff);

    List<HypertableChunkRow> findBanHistoryChunks(@Param("cutoff") OffsetDateTime cutoff);

    @Nullable OffsetDateTime selectMinTimestamp(
            @Param("qualifiedTable") String qualifiedTable,
            @Param("timeColumn") String timeColumn,
            @Param("cutoff") OffsetDateTime cutoff
    );

    @Nullable Integer chunkHasMatchingRow(
            @Param("qualifiedChunk") String qualifiedChunk,
            @Param("cutoff") OffsetDateTime cutoff,
            @Param("predicateSql") @Nullable String predicateSql,
            @Param("args") List<Object> args
    );

    int deleteChunkByCtidBatch(
            @Param("qualifiedChunk") String qualifiedChunk,
            @Param("cutoff") OffsetDateTime cutoff,
            @Param("predicateSql") @Nullable String predicateSql,
            @Param("args") List<Object> args,
            @Param("limit") int limit
    );

    int deleteBanHistoryWindowBatch(
            @Param("windowStart") OffsetDateTime windowStart,
            @Param("windowEnd") OffsetDateTime windowEnd,
            @Param("cutoff") OffsetDateTime cutoff,
            @Param("predicateSql") @Nullable String predicateSql,
            @Param("args") List<Object> args,
            @Param("limit") int limit
    );

    int deleteSwarmTrackerWindowBatch(
            @Param("windowStart") OffsetDateTime windowStart,
            @Param("windowEnd") OffsetDateTime windowEnd,
            @Param("cutoff") OffsetDateTime cutoff,
            @Param("predicateSql") @Nullable String predicateSql,
            @Param("args") List<Object> args,
            @Param("limit") int limit
    );
}
