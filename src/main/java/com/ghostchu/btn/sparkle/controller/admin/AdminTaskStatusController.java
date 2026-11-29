package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.service.audit.AuditWrite;
import com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Target;
import com.ghostchu.btn.sparkle.controller.admin.dto.TaskStatusModels.TaskStatusView;
import com.ghostchu.btn.sparkle.controller.admin.dto.TaskStatusModels.TaskStatusResponse;
import com.ghostchu.btn.sparkle.controller.admin.dto.TaskStatusModels.TaskTriggerResponse;
import com.ghostchu.btn.sparkle.exception.BusinessException;
import com.ghostchu.btn.sparkle.service.AnalyseModuleScheduler;
import com.ghostchu.btn.sparkle.service.tasks.TaskManualExecutionService;
import com.ghostchu.btn.sparkle.service.tasks.TaskStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Module.TASKS;
import static com.ghostchu.btn.sparkle.controller.admin.dto.OperationAuditModels.Operation.EXECUTE;

@RestController
@RequestMapping("/api/admin/tasks")
@RequiredArgsConstructor
public class AdminTaskStatusController {
    private final TaskStatusService taskStatusService;
    private final TaskManualExecutionService manualExecutionService;
    private final AnalyseModuleScheduler analyseModuleScheduler;

    @GetMapping
    @Operation(summary = "List monitored tasks and status",
            description = "Lists scheduled, event-driven and startup tasks with current activity, last result and recent "
                    + "execution history on this server.")
    @ApiResponse(responseCode = "200", description = "Monitored task definitions and their in-memory status snapshots.",
            useReturnTypeSchema = true)
    public TaskStatusResponse status() {
        return taskStatusService.snapshot();
    }

    @AuditWrite(module = TASKS, operation = EXECUTE, target = Target.TASK, submitted = true)
    @PostMapping("/{id}/run")
    @Operation(summary = "Run a monitored task",
            description = "Starts an eligible scheduled task immediately. The response confirms acceptance, and subsequent "
                    + "status requests report execution.")
    @ApiResponse(responseCode = "200", description = "Result confirming that the selected task was accepted for manual execution.",
            useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "The task is event-driven, a startup task, or otherwise unavailable for manual execution.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "404", description = "The task ID does not exist.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    @ApiResponse(responseCode = "409", description = "The task is disabled or already running.",
            content = @Content(mediaType = "application/json", schema = @Schema(ref = "#/components/schemas/ApiError")))
    public TaskTriggerResponse run(
            @Parameter(name = "id", in = ParameterIn.PATH, required = true,
                description = "Task identifier from the current task status listing.")
            @PathVariable String id
    ) throws BusinessException {
        TaskStatusView task = taskStatusService.task(id);
        if (task == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Task not found");
        }
        if ("EVENT".equals(task.scheduleType()) || "STARTUP".equals(task.scheduleType())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Only scheduled tasks can run manually");
        }
        if (!task.enabled()) {
            throw new BusinessException(HttpStatus.CONFLICT, "Task is disabled");
        }
        if (!task.manualExecutable()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Task cannot be run manually");
        }
        if (task.runningCount() > 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "Task is already running");
        }
        if (task.moduleId() != null) {
            analyseModuleScheduler.triggerNow(task.moduleId());
            return new TaskTriggerResponse(id, true);
        }
        return manualExecutionService.trigger(id);
    }
}
