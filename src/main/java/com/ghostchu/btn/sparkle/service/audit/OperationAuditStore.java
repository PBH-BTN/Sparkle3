package com.ghostchu.btn.sparkle.service.audit;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Entry;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Outcome;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Query;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Role;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Repository
@RequiredArgsConstructor
public class OperationAuditStore {
    private static final String SEARCH = """
            FROM public.operation_audit_events event
            LEFT JOIN public.operation_audit_identities actor ON actor.occurred_at = event.occurred_at
              AND actor.event_id = event.id AND actor.subject = 'ACTOR'
            LEFT JOIN LATERAL (
                SELECT count(*) AS links, min(identity.target_id) AS target_id
                FROM public.operation_audit_identities identity
                WHERE identity.occurred_at = event.occurred_at AND identity.event_id = event.id
                  AND identity.subject = 'TARGET'
            ) target ON event.private_target_links > 0
            WHERE event.occurred_at >= :from AND event.occurred_at < :to
            """;
    private static final String TARGET_ID = """
            CASE WHEN target.links = event.private_target_links THEN target.target_id ELSE event.public_target_id END
            """.strip();
    private static final String ACTOR_ANONYMIZED = "(event.has_actor AND actor.user_id IS NULL)";
    private static final String TARGET_ANONYMIZED =
            "(event.private_target_links > coalesce(target.links, 0))";

    private final JdbcClient jdbc;

    public void append(Draft draft, Outcome outcome) {
        Resource target = draft.resource();
        jdbc.sql("""
                INSERT INTO public.operation_audit_events
                  (occurred_at, id, request_id, actor_role, module, operation, action, outcome,
                   target_type, public_target_id, has_actor, private_target_links)
                VALUES (:time, :id, :request, :role, :module, :operation, :action, :outcome,
                   :type, :publicId, :hasActor, :targetLinks)
                """).param("time", draft.time()).param("id", draft.id()).param("request", draft.requestId())
                .param("role", draft.role().name()).param("module", draft.module().name())
                .param("operation", draft.operation().name()).param("action", draft.action())
                .param("outcome", outcome.name()).param("type", target.type().name())
                .param("publicId", target.publicId()).param("hasActor", draft.actorId() != null)
                .param("targetLinks", target.users().size()).update();

        // The finalizer holds FOR UPDATE on the user row. Acquire compatible locks in
        // user-ID order, then recheck completion in a fresh READ COMMITTED statement.
        List<Long> users = Stream.concat(Stream.ofNullable(draft.actorId()), target.users().stream())
                .distinct().sorted().toList();
        for (long userId : users) {
            boolean exists = jdbc.sql("""
                    SELECT id FROM public."user" WHERE id = :userId FOR KEY SHARE
                    """).param("userId", userId).query(Long.class).optional().isPresent();
            if (!exists || completed(userId)) {
                continue;
            }
            if (Long.valueOf(userId).equals(draft.actorId())) {
                link(draft, "ACTOR", userId, null);
            }
            if (target.users().contains(userId)) {
                link(draft, "TARGET", userId, target.privateId());
            }
        }
    }

    private boolean completed(long userId) {
        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM public.user_account_deletion_request
                    WHERE user_id = :userId AND status = 'COMPLETED'
                )
                """).param("userId", userId).query(Boolean.class).single();
    }

    private void link(Draft draft, String subject, long userId, String targetId) {
        jdbc.sql("""
                INSERT INTO public.operation_audit_identities (occurred_at, event_id, subject, user_id, target_id)
                VALUES (:time, :id, :subject, :userId, :targetId)
                """).param("time", draft.time()).param("id", draft.id()).param("subject", subject)
                .param("userId", userId).param("targetId", targetId).update();
    }

    public void anonymize(long userId) {
        jdbc.sql("DELETE FROM public.operation_audit_identities WHERE user_id = :userId")
                .param("userId", userId).update();
        // A formerly transferred application may have older audit links belonging
        // to its prior owner. The application ID now identifies the deleted user.
        jdbc.sql("""
                DELETE FROM public.operation_audit_identities identity
                USING public.userapp app, public.operation_audit_events event
                WHERE app.owner = :userId AND identity.subject = 'TARGET'
                  AND identity.target_id = app.id::text AND event.target_type = 'APPLICATION'
                  AND event.occurred_at = identity.occurred_at AND event.id = identity.event_id
                """).param("userId", userId).update();
    }

    Resource resource(Target type, String id) {
        if (id == null) {
            return new Resource(type, null, null, List.of());
        }
        return switch (type) {
            case USER -> new Resource(type, null, id, List.of(Long.parseLong(id)));
            case APPLICATION -> owned(type, id, "SELECT owner FROM public.userapp WHERE id = :id");
            case COMMENT -> owned(type, id, "SELECT author_user_id FROM public.ip_query_comments WHERE id = :id");
            case MESSAGE -> owned(type, id, """
                    SELECT sender_user_id FROM public.user_messages WHERE id = :id AND sender_user_id IS NOT NULL
                    UNION SELECT recipient_user_id FROM public.user_messages WHERE id = :id
                    """);
            case TOKEN -> owned(type, id, "SELECT user_id FROM public.user_api_tokens WHERE id = CAST(:id AS uuid)", id);
            case EXPORT -> owned(type, id, "SELECT user_id FROM public.data_export_jobs WHERE id = CAST(:id AS uuid)", id);
            case LICENSE -> new Resource(type, null, null, List.of());
            default -> new Resource(type, id, null, List.of());
        };
    }

    private Resource owned(Target type, String id, String sql) {
        return owned(type, id, sql, Long.valueOf(id));
    }

    private Resource owned(Target type, String id, String sql, Object typedId) {
        var users = jdbc.sql(sql).param("id", typedId).query(Long.class).list().stream()
                .filter(java.util.Objects::nonNull).distinct().toList();
        return new Resource(type, null, users.isEmpty() ? null : id, users);
    }

    public Page search(Query filters, OffsetDateTime from, OffsetDateTime to, int page, int size) {
        var conditions = new ArrayList<String>();
        var params = new HashMap<String, Object>();
        params.put("from", from);
        params.put("to", to);

        add(conditions, params, "actor.user_id", "actorId", filters.actorId());
        add(conditions, params, "event.actor_role", "role", filters.role());
        add(conditions, params, "event.module", "module", filters.module());
        add(conditions, params, "event.operation", "operation", filters.operation());
        add(conditions, params, "event.outcome", "outcome", filters.outcome());
        add(conditions, params, "event.target_type", "targetType", filters.targetType());
        add(conditions, params, "(" + TARGET_ID + ")", "targetId", filters.targetId());
        add(conditions, params, "event.request_id", "requestId", filters.requestId());
        add(conditions, params, "(" + ACTOR_ANONYMIZED + " OR " + TARGET_ANONYMIZED + ")",
                "anonymized", filters.anonymized());

        String where = SEARCH + (conditions.isEmpty() ? "" : " AND " + String.join(" AND ", conditions));
        long total = jdbc.sql("SELECT count(*) " + where).params(params).query(Long.class).single();
        if (total <= (long) (page - 1) * size) {
            return new Page(List.of(), page, size, total, (total + size - 1) / size);
        }
        params.put("size", size);
        params.put("offset", (long) (page - 1) * size);
        var records = jdbc.sql("""
                SELECT event.id, event.occurred_at, event.request_id, event.actor_role, event.module,
                       event.operation, event.action, event.outcome, event.target_type, actor.user_id,
                """ + TARGET_ID + " AS target_id, " + ACTOR_ANONYMIZED + " AS actor_anonymized, "
                + TARGET_ANONYMIZED + " AS target_anonymized " + where
                + " ORDER BY event.occurred_at DESC, event.id DESC LIMIT :size OFFSET :offset")
                .params(params).query((rs, row) -> new Entry(
                        rs.getObject("id", UUID.class), rs.getObject("occurred_at", OffsetDateTime.class),
                        rs.getObject("request_id", UUID.class), Role.valueOf(rs.getString("actor_role")),
                        Module.valueOf(rs.getString("module")), Operation.valueOf(rs.getString("operation")),
                        rs.getString("action"), Outcome.valueOf(rs.getString("outcome")),
                        Target.valueOf(rs.getString("target_type")), rs.getString("user_id"), rs.getString("target_id"),
                        rs.getBoolean("actor_anonymized"), rs.getBoolean("target_anonymized"))).list();
        return new Page(records, page, size, total, (total + size - 1) / size);
    }

    private static void add(List<String> conditions, Map<String, Object> params,
                            String column, String name, Object value) {
        if (value != null) {
            conditions.add(column + " = :" + name);
            params.put(name, value instanceof Enum<?> entry ? entry.name() : value);
        }
    }

    record Resource(Target type, String publicId, String privateId, List<Long> users) {}

    record Draft(UUID id, UUID requestId, OffsetDateTime time, Long actorId, Role role, Module module,
                 Operation operation, String action, Resource resource) {
        Draft withResource(Resource resource) {
            return new Draft(id, requestId, time, actorId, role, module, operation, action, resource);
        }
    }
}
