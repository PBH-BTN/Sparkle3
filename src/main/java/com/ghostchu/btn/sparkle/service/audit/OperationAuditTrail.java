package com.ghostchu.btn.sparkle.service.audit;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Outcome;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Role;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.entity.User;
import com.ghostchu.btn.sparkle.mapper.UserMapper;
import com.ghostchu.btn.sparkle.security.AdminPolicy;
import com.ghostchu.btn.sparkle.security.SparkleUserDetails;
import com.ghostchu.btn.sparkle.service.tasks.TaskRunResult;
import com.ghostchu.btn.sparkle.service.audit.OperationAuditStore.Draft;
import com.ghostchu.btn.sparkle.service.audit.OperationAuditStore.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
public class OperationAuditTrail {
    static final String REQUEST_STATE = OperationAuditTrail.class.getName() + ".state";
    public static final String REQUEST_HEADER = "X-Audit-Request-Id";
    private final UserMapper users;
    private final OperationAuditStore store;
    private final TransactionTemplate transactions;
    private final TransactionTemplate independent;
    private final ThreadLocal<ManualTask> manualTask = new ThreadLocal<>();

    public OperationAuditTrail(UserMapper users, OperationAuditStore store,
                               PlatformTransactionManager transactionManager) {
        this.users = users;
        this.store = store;
        this.transactions = new TransactionTemplate(transactionManager);
        this.independent = new TransactionTemplate(transactionManager);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    State begin(HttpServletRequest request, AuditWrite action, String name) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        User actor = authentication != null && authentication.getPrincipal() instanceof SparkleUserDetails principal
                ? users.selectById(principal.getUserId()) : null;
        var variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String targetId = variables instanceof Map<?, ?> values && values.get(action.targetVariable()) instanceof String id
                ? validId(action.target(), id) : null;
        if (targetId == null && actor != null && action.target() == Target.USER
                && action.targetVariable().isEmpty() && action.operation() == Operation.UPDATE) {
            targetId = actor.getId().toString();
        }
        var state = new State(create(UUID.randomUUID(), actor == null ? null : actor.getId(),
                role(actor), action.module(), action.operation(), name, new Resource(action.target(), null, null, List.of())),
                targetId);
        request.setAttribute(REQUEST_STATE, state);
        return state;
    }

    public void recordAccountChange(User actor, Operation operation, String action) {
        transactions.executeWithoutResult(status -> {
            var target = store.resource(Target.USER, actor.getId().toString());
            store.append(create(UUID.randomUUID(), actor.getId(), role(actor), Module.ACCOUNT, operation, action, target),
                    Outcome.SUCCEEDED);
        });
    }

    public void anonymizeCompletedAccount(long userId) {
        store.anonymize(userId);
        store.append(create(UUID.randomUUID(), null, Role.SYSTEM, Module.ACCOUNT, Operation.DELETE,
                "completeAccountDeletion", new Resource(Target.USER, null, null, List.of(userId))), Outcome.SUCCEEDED);
    }

    static Role role(User actor) {
        if (actor == null) {
            return Role.SYSTEM;
        }
        if (AdminPolicy.isAdmin(actor)) {
            return Role.ADMIN;
        }
        return AdminPolicy.isModerator(actor) ? Role.MODERATOR : Role.USER;
    }

    private static Draft create(UUID requestId, Long actorId, Role role, Module module, Operation operation,
                                String action, Resource resource) {
        return new Draft(UUID.randomUUID(), requestId, OffsetDateTime.now(ZoneOffset.UTC), actorId, role, module,
                operation, action, resource);
    }

    void loadTarget(State state) {
        if (state.targetId != null) {
            state.draft = state.draft.withResource(store.resource(state.draft.resource().type(), state.targetId));
        }
    }

    void includeApplicationOwnerAfterUpdate(State state) {
        Resource before = state.draft.resource();
        if (before.type() != Target.APPLICATION || state.targetId == null) {
            return;
        }
        Resource after = store.resource(Target.APPLICATION, state.targetId);
        var owners = java.util.stream.Stream.concat(before.users().stream(), after.users().stream())
                .distinct().toList();
        state.draft = state.draft.withResource(new Resource(Target.APPLICATION, null, state.targetId, owners));
    }

    public static void identifyVerifiedActor(long userId) {
        if (userId > 0 && RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request
                && request.getRequest().getAttribute(REQUEST_STATE) instanceof State state) {
            state.verifiedActorId = userId;
        }
    }

    void applyVerifiedActor(State state) {
        if (state.verifiedActorId == null) {
            return;
        }
        User actor = users.selectById(state.verifiedActorId);
        Draft draft = state.draft;
        Resource target = store.resource(Target.USER, state.verifiedActorId.toString());
        state.draft = new Draft(draft.id(), draft.requestId(), draft.time(), state.verifiedActorId, role(actor),
                draft.module(), draft.operation(), draft.action(), target);
    }

    void createdTarget(State state, String id, boolean actorIsCreatedUser) {
        Target type = state.draft.resource().type();
        String target = validId(type, id);
        if (target != null && state.targetId == null && state.draft.resource().users().isEmpty()) {
            Resource resource = store.resource(type, target);
            state.draft = actorIsCreatedUser
                    ? create(state.draft.requestId(), Long.valueOf(target), Role.USER,
                            state.draft.module(), state.draft.operation(), state.draft.action(), resource)
                    : state.draft.withResource(resource);
        }
    }

    private static String validId(Target type, String value) {
        if (value == null || value.isEmpty() || type == Target.NONE || type == Target.SETTINGS) {
            return null;
        }
        try {
            if (type == Target.TOKEN || type == Target.EXPORT) {
                var identifier = UUID.fromString(value).toString();
                return identifier.equalsIgnoreCase(value) ? identifier : null;
            }
            if (value.chars().allMatch(c -> c >= '0' && c <= '9')) {
                long id = Long.parseLong(value);
                return id > 0 ? Long.toString(id) : null;
            }
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        return null;
    }

    TransactionTemplate transactions() {
        return transactions;
    }

    void append(State state, Outcome outcome) {
        store.append(state.draft, outcome);
    }

    void recordIndependently(State state, Outcome outcome) {
        if (state.finished) {
            return;
        }
        state.finished = true;
        try {
            independent.executeWithoutResult(status -> append(state, outcome));
        } catch (RuntimeException exception) {
            log.error("Unable to persist audit outcome for request {}", state.draft.requestId(), exception);
        }
    }

    public Runnable trackTask(String taskId, Runnable action) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request)
                || !(request.getRequest().getAttribute(REQUEST_STATE) instanceof State state)) {
            return action;
        }
        // The caller supplies an ID resolved through the manual-task registry.
        Draft triggered = state.draft.withResource(new Resource(Target.TASK, taskId, null, List.of()));
        state.draft = triggered;
        return () -> {
            var task = new ManualTask(taskId);
            manualTask.set(task);
            try {
                action.run();
            } finally {
                manualTask.remove();
                Draft completed = create(triggered.requestId(), triggered.actorId(), triggered.role(),
                        triggered.module(), triggered.operation(), "completeManualTask", triggered.resource());
                recordIndependently(new State(completed, null), task.outcome);
            }
        };
    }

    public void completeTask(String taskId, TaskRunResult result) {
        ManualTask observed = manualTask.get();
        if (observed != null && observed.id.equals(taskId)) {
            observed.outcome = switch (result) {
                case SUCCESS -> Outcome.SUCCEEDED;
                case FAILED -> Outcome.FAILED;
                case SKIPPED -> Outcome.SKIPPED;
            };
        }
    }

    private static final class ManualTask {
        private final String id;
        private Outcome outcome = Outcome.FAILED;

        private ManualTask(String id) {
            this.id = id;
        }
    }

    static final class State {
        Draft draft;
        final String targetId;
        Long verifiedActorId;
        boolean finished;

        State(Draft draft, String targetId) {
            this.draft = draft;
            this.targetId = targetId;
        }
    }
}
