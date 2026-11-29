package com.ghostchu.btn.sparkle.service.audit;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Outcome;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class AuditWebConfiguration implements WebMvcConfigurer {
    private final org.springframework.beans.factory.ObjectProvider<OperationAuditTrail> trail;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        OperationAuditTrail audit = trail.getIfAvailable();
        if (audit == null) {
            return;
        }
        registry.addInterceptor(interceptor(audit)).excludePathPatterns("/ping", "/ping/**")
                .order(Ordered.HIGHEST_PRECEDENCE);
    }

    static HandlerInterceptor interceptor(OperationAuditTrail audit) {
        return new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (handler instanceof HandlerMethod method) {
                    AuditWrite annotation = method.getMethodAnnotation(AuditWrite.class);
                    if (annotation != null && annotation.operation() != Operation.IGNORE) {
                        String route = request.getMethod() + " "
                                + request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                        var state = audit.begin(request, annotation, route);
                        response.setHeader(OperationAuditTrail.REQUEST_HEADER, state.draft.requestId().toString());
                    }
                }
                return true;
            }

            @Override
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                        Object handler, Exception exception) {
                if (request.getAttribute(OperationAuditTrail.REQUEST_STATE) instanceof OperationAuditTrail.State state
                        && !state.finished) {
                    Outcome outcome = exception != null || response.getStatus() >= 500
                            ? Outcome.FAILED : Outcome.REJECTED;
                    audit.recordIndependently(state, outcome);
                }
            }
        };
    }
}
