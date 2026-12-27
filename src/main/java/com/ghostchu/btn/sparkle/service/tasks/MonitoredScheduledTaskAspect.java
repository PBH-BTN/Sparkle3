package com.ghostchu.btn.sparkle.service.tasks;

import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

@Aspect
@Component
@RequiredArgsConstructor
public class MonitoredScheduledTaskAspect {
    private final TaskStatusService taskStatusService;

    @Around("@annotation(monitoredTask)")
    public Object monitor(
            ProceedingJoinPoint joinPoint,
            MonitoredScheduledTask monitoredTask
    ) throws Throwable {
        taskStatusService.ensure(monitoredTask);
        String trigger = monitoredTask.scheduleType() == TaskScheduleType.STARTUP ? "STARTUP"
                : monitoredTask.scheduleType() == TaskScheduleType.EVENT ? "EVENT"
                : taskStatusService.consumeScheduledTrigger(monitoredTask.id());
        TaskStatusService.TaskExecution execution = taskStatusService.begin(monitoredTask.id(), trigger);
        try (var outcome = new MonitoredTaskOutcome("MANUAL".equals(trigger))) {
            Object result = joinPoint.proceed();
            outcome.finish(execution);
            return result;
        } catch (Throwable throwable) {
            execution.failure(throwable);
            throw throwable;
        }
    }
}
