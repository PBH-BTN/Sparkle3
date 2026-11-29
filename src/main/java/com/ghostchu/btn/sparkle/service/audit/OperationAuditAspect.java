package com.ghostchu.btn.sparkle.service.audit;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Outcome;
import com.ghostchu.btn.sparkle.wrapper.StdResp;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;

@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 20)
@RequiredArgsConstructor
public class OperationAuditAspect {
    private final OperationAuditTrail audit;

    @Around("@annotation(action)")
    public Object record(ProceedingJoinPoint invocation, AuditWrite action) throws Throwable {
        if (action.operation() == Operation.IGNORE
                || !(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request)
                || !(request.getRequest().getAttribute(OperationAuditTrail.REQUEST_STATE)
                        instanceof OperationAuditTrail.State state)) {
            return invocation.proceed();
        }
        try {
            Object result;
            if (action.independent()) {
                audit.loadTarget(state);
                result = invocation.proceed();
                Object response = result;
                audit.transactions().executeWithoutResult(status -> persist(state, action, response));
            } else {
                result = audit.transactions().execute(status -> {
                    try {
                        audit.loadTarget(state);
                        Object response = invocation.proceed();
                        if (failed(response)) {
                            status.setRollbackOnly();
                        } else {
                            persist(state, action, response);
                        }
                        return response;
                    } catch (Throwable cause) {
                        throw new WriteFailure(cause);
                    }
                });
            }
            if (failed(result)) {
                audit.recordIndependently(state, result instanceof ResponseEntity<?> response
                        && response.getStatusCode().is5xxServerError() ? Outcome.FAILED : Outcome.REJECTED);
            } else {
                state.finished = true;
            }
            return result;
        } catch (WriteFailure failure) {
            throw failure.getCause();
        }
    }

    private void persist(OperationAuditTrail.State state, AuditWrite action, Object result) {
        if (!failed(result)) {
            audit.applyVerifiedActor(state);
            if (action.operation() == Operation.CREATE) {
                audit.createdTarget(state, returnedId(result), action.actorIsCreatedUser());
            }
            if (action.operation() == Operation.UPDATE) {
                audit.includeApplicationOwnerAfterUpdate(state);
            }
            audit.append(state, action.submitted() ? Outcome.SUBMITTED : Outcome.SUCCEEDED);
        }
    }

    private static boolean failed(Object result) {
        if (result instanceof ResponseEntity<?> response) {
            return response.getStatusCode().isError() || failed(response.getBody());
        }
        return result instanceof StdResp<?> response && !response.isSuccess();
    }

    private static String returnedId(Object result) {
        Object body = result instanceof ResponseEntity<?> response ? response.getBody() : result;
        if (body instanceof StdResp<?> response) {
            body = response.getData();
        }
        if (body == null) {
            return null;
        }
        for (String accessor : new String[] {"id", "getId", "jobId", "tokenId", "userId", "uid"}) {
            try {
                Method method = body.getClass().getMethod(accessor);
                Object id = method.invoke(body);
                if (id instanceof Long || id instanceof java.util.UUID || id instanceof String) {
                    return id.toString();
                }
            } catch (ReflectiveOperationException ignored) {
                // Some operations return an acknowledgement without a resource ID.
            }
        }
        return null;
    }

    private static final class WriteFailure extends RuntimeException {
        WriteFailure(Throwable cause) {
            super(cause);
        }
    }
}
