package com.ghostchu.btn.sparkle.service.audit;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AuditWriteCoverageTest {
    @Test
    void businessWriteMappingsExplicitlyDeclareTheirAuditBehavior() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        var uncovered = new ArrayList<String>();
        var mutatingMethods = EnumSet.of(RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE);
        var readOnlyWithoutMethod = Set.of("forward", "index");
        for (var bean : scanner.findCandidateComponents("com.ghostchu.btn.sparkle.controller")) {
            var type = Class.forName(bean.getBeanClassName());
            if (type.getPackageName().contains(".controller.ping")) {
                continue;
            }
            for (var method : type.getDeclaredMethods()) {
                var mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null) {
                    continue;
                }
                boolean write = Arrays.stream(mapping.method()).anyMatch(mutatingMethods::contains);
                boolean debugWrite = type.getPackageName().endsWith(".debug")
                        && Arrays.stream(mapping.path()).anyMatch(value -> value.startsWith("/execute"));
                boolean unrestricted = mapping.method().length == 0 && !readOnlyWithoutMethod.contains(method.getName());
                var action = method.getAnnotation(AuditWrite.class);
                if ((write || debugWrite || unrestricted) && (action == null
                        || (debugWrite && action.operation() == Operation.IGNORE))) {
                    uncovered.add(type.getSimpleName() + "#" + method.getName());
                }
            }
        }
        assertTrue(uncovered.isEmpty(), () -> "Mappings missing an audit declaration: " + uncovered);
    }
}
