package com.ghostchu.btn.sparkle.service.audit;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Entry;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Outcome;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Page;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Query;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Role;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.mapper.OperationAuditMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

@Repository
@RequiredArgsConstructor
public class OperationAuditStore {
    private final OperationAuditMapper mapper;

    public void append(Draft draft, Outcome outcome) {
        Resource target = draft.resource();
        mapper.insertEvent(
                draft.time(), draft.id(), draft.requestId(),
                draft.role().name(), draft.module().name(), draft.operation().name(),
                draft.action(), outcome.name(), target.type().name(),
                target.publicId(), draft.actorId() != null, target.users().size()
        );

        // The finalizer holds FOR UPDATE on the user row. Acquire compatible locks in
        // user-ID order, then recheck completion in a fresh READ COMMITTED statement.
        List<Long> users = Stream.concat(Stream.ofNullable(draft.actorId()), target.users().stream())
                .distinct().sorted().toList();
        for (long userId : users) {
            boolean exists = mapper.lockUserForKeyShare(userId) != null;
            if (!exists || mapper.isAccountDeletionCompleted(userId)) {
                continue;
            }
            if (Long.valueOf(userId).equals(draft.actorId())) {
                mapper.insertIdentity(draft.time(), draft.id(), "ACTOR", userId, null);
            }
            if (target.users().contains(userId)) {
                mapper.insertIdentity(draft.time(), draft.id(), "TARGET", userId, target.privateId());
            }
        }
    }

    public void anonymize(long userId) {
        mapper.deleteUserIdentities(userId);
        // A formerly transferred application may have older audit links belonging
        // to its prior owner. The application ID now identifies the deleted user.
        mapper.deleteUserApplicationTargetIdentities(userId);
    }

    Resource resource(Target type, String id) {
        if (id == null) {
            return new Resource(type, null, null, List.of());
        }
        return switch (type) {
            case USER -> new Resource(type, null, id, List.of(Long.parseLong(id)));
            case APPLICATION -> owned(type, id, mapper.findApplicationOwners(Long.parseLong(id)));
            case COMMENT -> owned(type, id, mapper.findCommentAuthors(Long.parseLong(id)));
            case MESSAGE -> owned(type, id, mapper.findMessageParticipants(Long.parseLong(id)));
            case TOKEN -> owned(type, id, mapper.findTokenOwners(id));
            case EXPORT -> owned(type, id, mapper.findExportOwners(id));
            case LICENSE -> new Resource(type, null, null, List.of());
            default -> new Resource(type, id, null, List.of());
        };
    }

    private Resource owned(Target type, String id, List<Long> rawUsers) {
        var users = rawUsers.stream().filter(Objects::nonNull).distinct().toList();
        return new Resource(type, null, users.isEmpty() ? null : id, users);
    }

    public Page search(Query filters, OffsetDateTime from, OffsetDateTime to, int page, int size) {
        String role = enumName(filters.role());
        String module = enumName(filters.module());
        String operation = enumName(filters.operation());
        String outcome = enumName(filters.outcome());
        String targetType = enumName(filters.targetType());

        long total = mapper.countEvents(from, to, filters.actorId(), role, module, operation,
                outcome, targetType, filters.targetId(), filters.requestId(), filters.anonymized());
        long offset = (long) (page - 1) * size;
        if (total <= offset) {
            return new Page(List.of(), page, size, total, (total + size - 1) / size);
        }
        var records = mapper.searchEvents(from, to, filters.actorId(), role, module, operation,
                        outcome, targetType, filters.targetId(), filters.requestId(), filters.anonymized(), size, offset)
                .stream()
                .map(row -> new Entry(
                        row.id(), row.occurredAt(), row.requestId(), Role.valueOf(row.actorRole()),
                        Module.valueOf(row.module()), Operation.valueOf(row.operation()),
                        row.action(), Outcome.valueOf(row.outcome()),
                        Target.valueOf(row.targetType()), row.userId(), row.targetId(),
                        row.actorAnonymized(), row.targetAnonymized()))
                .toList();
        return new Page(records, page, size, total, (total + size - 1) / size);
    }

    private static String enumName(Enum<?> value) {
        return value == null ? null : value.name();
    }

    record Resource(Target type, String publicId, String privateId, List<Long> users) {}

    record Draft(UUID id, UUID requestId, OffsetDateTime time, Long actorId, Role role, Module module,
                 Operation operation, String action, Resource resource) {
        Draft withResource(Resource resource) {
            return new Draft(id, requestId, time, actorId, role, module, operation, action, resource);
        }
    }
}
