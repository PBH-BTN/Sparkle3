package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
public interface MailAuditMapper {
    record MailAuditRow(
            String id,
            OffsetDateTime sentAt,
            String fromAddress,
            String recipientAddress,
            String subject,
            boolean blindCopied
    ) {
    }

    int insertSent(
            @Param("sentAt") OffsetDateTime sentAt,
            @Param("fromAddress") String fromAddress,
            @Param("recipientAddress") String recipientAddress,
            @Param("subject") String subject,
            @Param("blindCopied") boolean blindCopied
    );

    long countSince(@Param("cutoff") OffsetDateTime cutoff);

    List<MailAuditRow> listSince(
            @Param("cutoff") OffsetDateTime cutoff,
            @Param("limit") int limit,
            @Param("offset") long offset
    );

    int cleanupExpiredBatch(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);
}
