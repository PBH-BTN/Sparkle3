package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.jetbrains.annotations.Nullable;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Mapper
public interface OperationAuditMapper {
    record AuditEventRow(
            UUID id,
            OffsetDateTime occurredAt,
            UUID requestId,
            String actorRole,
            String module,
            String operation,
            String action,
            String outcome,
            String targetType,
            @Nullable String userId,
            @Nullable String targetId,
            boolean actorAnonymized,
            boolean targetAnonymized
    ) {
    }

    int insertEvent(
            @Param("time") OffsetDateTime time,
            @Param("id") UUID id,
            @Param("requestId") UUID requestId,
            @Param("role") String role,
            @Param("module") String module,
            @Param("operation") String operation,
            @Param("action") String action,
            @Param("outcome") String outcome,
            @Param("targetType") String targetType,
            @Param("publicId") @Nullable String publicId,
            @Param("hasActor") boolean hasActor,
            @Param("targetLinks") int targetLinks
    );

    @Nullable Long lockUserForKeyShare(@Param("userId") long userId);

    boolean isAccountDeletionCompleted(@Param("userId") long userId);

    int insertIdentity(
            @Param("time") OffsetDateTime time,
            @Param("id") UUID id,
            @Param("subject") String subject,
            @Param("userId") long userId,
            @Param("targetId") @Nullable String targetId
    );

    int deleteUserIdentities(@Param("userId") long userId);

    int deleteUserApplicationTargetIdentities(@Param("userId") long userId);

    List<Long> findApplicationOwners(@Param("id") long id);

    List<Long> findCommentAuthors(@Param("id") long id);

    List<Long> findMessageParticipants(@Param("id") long id);

    List<Long> findTokenOwners(@Param("id") String id);

    List<Long> findExportOwners(@Param("id") String id);

    long countEvents(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("actorId") @Nullable Long actorId,
            @Param("role") @Nullable String role,
            @Param("module") @Nullable String module,
            @Param("operation") @Nullable String operation,
            @Param("outcome") @Nullable String outcome,
            @Param("targetType") @Nullable String targetType,
            @Param("targetId") @Nullable String targetId,
            @Param("requestId") @Nullable UUID requestId,
            @Param("anonymized") @Nullable Boolean anonymized
    );

    List<AuditEventRow> searchEvents(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            @Param("actorId") @Nullable Long actorId,
            @Param("role") @Nullable String role,
            @Param("module") @Nullable String module,
            @Param("operation") @Nullable String operation,
            @Param("outcome") @Nullable String outcome,
            @Param("targetType") @Nullable String targetType,
            @Param("targetId") @Nullable String targetId,
            @Param("requestId") @Nullable UUID requestId,
            @Param("anonymized") @Nullable Boolean anonymized,
            @Param("size") int size,
            @Param("offset") long offset
    );
}
