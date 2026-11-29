package com.ghostchu.btn.sparkle.controller.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class OperationAuditModels {
    private OperationAuditModels() {}

    public enum Role { USER, MODERATOR, ADMIN, SYSTEM }
    public enum Module { ACCOUNT, USERS, APPLICATIONS, CONTENT, MEMBERSHIPS, CONFIGURATION, TASKS, DATA, INTEGRATIONS }
    public enum Operation { CREATE, UPDATE, DELETE, EXECUTE, IGNORE }
    public enum Outcome { SUCCEEDED, SUBMITTED, REJECTED, FAILED, SKIPPED }
    public enum Target {
        USER, APPLICATION, COMMENT, MESSAGE, TOKEN, EXPORT, ANNOUNCEMENT, GROUP, RULE, LICENSE, TASK, SETTINGS, NONE
    }

    public record Query(
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            @Schema(description = "Inclusive ISO-8601 start time. Defaults to the last seven days.") OffsetDateTime from,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
            @Schema(description = "Exclusive ISO-8601 end time.") OffsetDateTime to,
            @Schema(description = "Current, non-anonymized actor user ID.") Long actorId,
            @Schema(description = "Role held by the actor at the time of the operation.") Role role,
            @Schema(description = "Business module.") Module module,
            @Schema(description = "Operation type.") Operation operation,
            @Schema(description = "Recorded outcome.") Outcome outcome,
            @Schema(description = "Type of the resource affected by the operation.") Target targetType,
            @Schema(description = "Exact resource ID.") String targetId,
            @Schema(description = "Server-generated request correlation identifier.") UUID requestId,
            @Schema(description = "Whether either identity has been anonymized.") Boolean anonymized,
            @Schema(description = "One-based page number. Defaults to 1.") Integer page,
            @Schema(description = "Page size from 1 to 100. Defaults to 25.") Integer size
    ) {}

    public record Entry(
            @Schema(description = "Audit event identifier.") UUID id,
            @Schema(description = "Time of the event.") OffsetDateTime occurredAt,
            @Schema(description = "Server-generated request correlation identifier.") UUID requestId,
            @Schema(description = "Role held by the actor at the time of the operation.") Role role,
            @Schema(description = "Business module.") Module module,
            @Schema(description = "Operation type.") Operation operation,
            @Schema(description = "Operation code or HTTP method and route template.") String action,
            @Schema(description = "Recorded outcome.") Outcome outcome,
            @Schema(description = "Type of the resource affected by the operation.") Target targetType,
            @Schema(type = "string", description = "Decimal user ID, when the identity is available.") String actorId,
            @Schema(description = "Resource identifier when available.") String targetId,
            @Schema(description = "Whether the actor identity was removed.") boolean actorAnonymized,
            @Schema(description = "Whether a target identity was removed.") boolean targetAnonymized
    ) {}

    public record Page(
            @Schema(description = "Matching audit events on this page.") List<Entry> records,
            @Schema(description = "One-based page number.") int current,
            @Schema(description = "Maximum records per page.") int size,
            @Schema(description = "Total matching records.") long total,
            @Schema(description = "Total matching pages.") long pages
    ) {}
}
