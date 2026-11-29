package com.ghostchu.btn.sparkle.service.audit;

import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;


@java.lang.annotation.Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditWrite {
    Module module();

    Operation operation();

    Target target() default Target.NONE;

    String targetVariable() default "";

    boolean actorIsCreatedUser() default false;

    boolean submitted() default false;

    // Operations which already manage independent transactions or external side effects.
    boolean independent() default false;
}
