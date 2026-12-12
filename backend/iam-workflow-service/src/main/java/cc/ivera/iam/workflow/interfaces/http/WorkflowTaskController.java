package cc.ivera.iam.workflow.interfaces.http;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.workflow.application.service.HandleApprovalTaskUseCase;
import cc.ivera.iam.workflow.application.service.QueryWorkflowWorkbenchUseCase;
import cc.ivera.iam.workflow.domain.model.AddSignMode;
import cc.ivera.iam.workflow.domain.model.ReturnTargetType;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;
import cc.ivera.iam.workflow.domain.model.WorkflowCcRecord;
import cc.ivera.iam.workflow.domain.model.WorkflowHighlightData;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceExt;
import cc.ivera.iam.workflow.domain.model.WorkflowTaskItem;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import cc.ivera.iam.common.web.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workflow")
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowTaskController {

    private final HandleApprovalTaskUseCase taskUseCase;
    private final QueryWorkflowWorkbenchUseCase queryUseCase;

    public WorkflowTaskController(
            HandleApprovalTaskUseCase taskUseCase,
            QueryWorkflowWorkbenchUseCase queryUseCase) {
        this.taskUseCase = Objects.requireNonNull(taskUseCase);
        this.queryUseCase = Objects.requireNonNull(queryUseCase);
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(TrustedContextViolationException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.errorCode(), ex.getMessage(), UUID.randomUUID().toString()));
    }

    @GetMapping("/tasks/pending")
    public ResponseEntity<ApiResponse<List<WorkflowTaskItem>>> listPendingTasks(
            @RequestParam Long tenantId,
            @RequestParam Long userId,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        long resolvedUserId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, userId);
        return ResponseEntity.ok(ApiResponse.ok(queryUseCase.listPendingTasks(resolvedTenantId, resolvedUserId), traceId));
    }

    @GetMapping("/tasks/handled")
    public ResponseEntity<ApiResponse<List<WorkflowTaskItem>>> listHandledTasks(
            @RequestParam Long tenantId,
            @RequestParam Long userId,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        long resolvedUserId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, userId);
        return ResponseEntity.ok(ApiResponse.ok(queryUseCase.listHandledTasks(resolvedTenantId, resolvedUserId), traceId));
    }

    @GetMapping("/instances/my-submitted")
    public ResponseEntity<ApiResponse<List<WorkflowInstanceDto>>> listMySubmitted(
            @RequestParam Long tenantId,
            @RequestParam Long userId,
            @RequestParam(required = false) String status,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        long resolvedUserId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, userId);
        List<WorkflowInstanceDto> dtos = queryUseCase.listMySubmitted(resolvedTenantId, resolvedUserId, status).stream()
                .map(WorkflowInstanceDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/instances")
    @RequirePermission(resource = "workflow-instance", operation = "read-all")
    public ResponseEntity<ApiResponse<List<WorkflowInstanceDto>>> listAllInstances(
            @RequestParam Long tenantId,
            @RequestParam(required = false) String status,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        List<WorkflowInstanceDto> dtos = queryUseCase.listAllInstances(resolvedTenantId, status).stream()
                .map(WorkflowInstanceDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/instances/my/{businessKey}")
    public ResponseEntity<ApiResponse<InstanceDetailDto>> getMyInstanceDetail(
            @RequestParam Long tenantId,
            @RequestParam(required = false) Long userId,
            @PathVariable String businessKey,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        long resolvedUserId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, userId);
        try {
            var detail = queryUseCase.getInstanceDetailForParticipant(resolvedTenantId, businessKey, resolvedUserId);
            return ResponseEntity.ok(ApiResponse.ok(InstanceDetailDto.from(detail), traceId));
        } catch (SecurityException ex) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("IAM_WORKFLOW_ACCESS_DENIED", "无权查看非本人参与的审批流程详情", traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_WORKFLOW_INSTANCE_NOT_FOUND", ex.getMessage(), traceId));
        }
    }

    @GetMapping("/instances/{businessKey}")
    @RequirePermission(resource = "workflow-instance", operation = "read-all")
    public ResponseEntity<ApiResponse<InstanceDetailDto>> getInstanceDetail(
            @RequestParam Long tenantId,
            @PathVariable String businessKey,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        try {
            var detail = queryUseCase.getInstanceDetail(resolvedTenantId, businessKey);
            return ResponseEntity.ok(ApiResponse.ok(InstanceDetailDto.from(detail), traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_WORKFLOW_INSTANCE_NOT_FOUND", ex.getMessage(), traceId));
        }
    }

    @GetMapping("/cc/my-records")
    public ResponseEntity<ApiResponse<List<WorkflowCcDto>>> listMyCc(
            @RequestParam Long tenantId,
            @RequestParam Long userId,
            @RequestParam(required = false) String readStatus,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        long resolvedUserId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, userId);
        List<WorkflowCcDto> dtos = queryUseCase.listMyCcRecords(resolvedTenantId, resolvedUserId, readStatus).stream()
                .map(WorkflowCcDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @PostMapping("/cc/{id}/read")
    @RequirePermission(resource = "workflow-task", operation = "read")
    public ResponseEntity<ApiResponse<Boolean>> markCcRead(
            @PathVariable Long id,
            @RequestParam Long tenantId,
            @RequestParam Long userId,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        long resolvedUserId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, userId);
        return ResponseEntity.ok(ApiResponse.ok(queryUseCase.markCcRead(resolvedTenantId, id, resolvedUserId), traceId));
    }

    @GetMapping("/tasks/{taskId}/returnable-nodes")
    @RequirePermission(resource = "workflow-task", operation = "read")
    public ResponseEntity<ApiResponse<List<FlowableEnginePort.ReturnableNode>>> listReturnableNodes(
            @PathVariable String taskId,
            @RequestParam Long tenantId,
            @RequestParam(required = false) Long userId,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        long resolvedOperatorId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, userId);
        try {
            return ResponseEntity.ok(ApiResponse.ok(
                    taskUseCase.listReturnableNodes(resolvedTenantId, taskId, resolvedOperatorId), traceId));
        } catch (IllegalStateException ex) {
            return mapException(ex, traceId);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_APPROVAL_TASK_NOT_FOUND", ex.getMessage(), traceId));
        }
    }

    @PostMapping("/tasks/{taskId}/approve")
    @RequirePermission(resource = "workflow-task", operation = "approve")
    public ResponseEntity<ApiResponse<FlowableEnginePort.TaskOperationResult>> approveTask(
            @PathVariable String taskId,
            @Valid @RequestBody TaskDecisionRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedOperatorId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.operatorUserId());
        try {
            var res = taskUseCase.approveTask(resolvedTenantId, taskId, resolvedOperatorId, request.comment());
            return ResponseEntity.ok(ApiResponse.ok(res, traceId));
        } catch (IllegalStateException ex) {
            return mapException(ex, traceId);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_APPROVAL_TASK_NOT_FOUND", ex.getMessage(), traceId));
        }
    }

    @PostMapping("/tasks/{taskId}/reject")
    @RequirePermission(resource = "workflow-task", operation = "reject")
    public ResponseEntity<ApiResponse<FlowableEnginePort.TaskOperationResult>> rejectTask(
            @PathVariable String taskId,
            @Valid @RequestBody TaskDecisionRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedOperatorId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.operatorUserId());
        try {
            var res = taskUseCase.rejectTask(resolvedTenantId, taskId, resolvedOperatorId, request.comment());
            return ResponseEntity.ok(ApiResponse.ok(res, traceId));
        } catch (IllegalStateException ex) {
            return mapException(ex, traceId);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_APPROVAL_TASK_NOT_FOUND", ex.getMessage(), traceId));
        }
    }

    @PostMapping("/tasks/{taskId}/return")
    @RequirePermission(resource = "workflow-task", operation = "return")
    public ResponseEntity<ApiResponse<FlowableEnginePort.TaskOperationResult>> returnTask(
            @PathVariable String taskId,
            @Valid @RequestBody TaskReturnRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedOperatorId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.operatorUserId());
        try {
            var res = taskUseCase.returnTask(
                    resolvedTenantId,
                    taskId,
                    resolvedOperatorId,
                    ReturnTargetType.valueOf(request.targetType()),
                    request.targetActivityId(),
                    request.comment());
            return ResponseEntity.ok(ApiResponse.ok(res, traceId));
        } catch (IllegalStateException ex) {
            return mapException(ex, traceId);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("IAM_APPROVAL_RETURN_INVALID", ex.getMessage(), traceId));
        }
    }

    @PostMapping("/tasks/{taskId}/transfer")
    @RequirePermission(resource = "workflow-task", operation = "transfer")
    public ResponseEntity<ApiResponse<Void>> transferTask(
            @PathVariable String taskId,
            @Valid @RequestBody TaskTransferRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedOperatorId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.operatorUserId());
        try {
            taskUseCase.transferTask(
                    resolvedTenantId, taskId, resolvedOperatorId, request.targetUserId(), request.comment());
            return ResponseEntity.ok(ApiResponse.ok(null, traceId));
        } catch (IllegalStateException ex) {
            return mapVoidException(ex, traceId);
        }
    }

    @PostMapping("/tasks/{taskId}/add-sign")
    @RequirePermission(resource = "workflow-task", operation = "add-sign")
    public ResponseEntity<ApiResponse<Void>> addSignTask(
            @PathVariable String taskId,
            @Valid @RequestBody TaskAddSignRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedOperatorId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.operatorUserId());
        try {
            taskUseCase.addSignTask(
                    resolvedTenantId,
                    taskId,
                    resolvedOperatorId,
                    AddSignMode.valueOf(request.mode()),
                    request.additionalUserIds(),
                    request.comment());
            return ResponseEntity.ok(ApiResponse.ok(null, traceId));
        } catch (IllegalStateException ex) {
            return mapVoidException(ex, traceId);
        }
    }

    @PostMapping("/instances/{businessKey}/resubmit")
    @RequirePermission(resource = "workflow-task", operation = "resubmit")
    public ResponseEntity<ApiResponse<Void>> resubmitInstance(
            @PathVariable String businessKey,
            @Valid @RequestBody ResubmitRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedApplicantId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.applicantUserId());
        try {
            taskUseCase.resubmitByBusinessKey(
                    resolvedTenantId,
                    businessKey,
                    resolvedApplicantId,
                    request.justification(),
                    request.durationHours() == null ? 168 : request.durationHours());
            return ResponseEntity.ok(ApiResponse.ok(null, traceId));
        } catch (IllegalStateException ex) {
            return mapVoidException(ex, traceId);
        }
    }

    @PostMapping("/instances/{businessKey}/cancel")
    @RequirePermission(resource = "workflow-task", operation = "cancel")
    public ResponseEntity<ApiResponse<Void>> cancelInstance(
            @PathVariable String businessKey,
            @Valid @RequestBody CancelRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        long resolvedApplicantId = TrustedRequestContextResolver.resolveSubjectId(servletRequest, request.applicantUserId());
        try {
            taskUseCase.cancelByBusinessKey(
                    resolvedTenantId, businessKey, resolvedApplicantId, request.reason());
            return ResponseEntity.ok(ApiResponse.ok(null, traceId));
        } catch (IllegalStateException ex) {
            return mapVoidException(ex, traceId);
        }
    }

    private static <T> ResponseEntity<ApiResponse<T>> mapException(IllegalStateException ex, String traceId) {
        String msg = ex.getMessage() == null ? "" : ex.getMessage();
        HttpStatus status = msg.contains("IAM_APPROVAL_TASK_NOT_ASSIGNED") ? HttpStatus.FORBIDDEN : HttpStatus.CONFLICT;
        String code = extractCode(msg, "IAM_APPROVAL_CONFLICT");
        return ResponseEntity.status(status).body(ApiResponse.error(code, msg, traceId));
    }

    private static ResponseEntity<ApiResponse<Void>> mapVoidException(IllegalStateException ex, String traceId) {
        return mapException(ex, traceId);
    }

    private static String extractCode(String msg, String fallback) {
        if (msg != null && msg.contains(":")) {
            String prefix = msg.substring(0, msg.indexOf(':')).trim();
            if (prefix.startsWith("IAM_")) {
                return prefix;
            }
        }
        return fallback;
    }

    public record TaskDecisionRequest(
            @NotNull Long tenantId,
            @NotNull Long operatorUserId,
            String comment) {
    }

    public record TaskReturnRequest(
            @NotNull Long tenantId,
            @NotNull Long operatorUserId,
            @NotBlank String targetType,
            String targetActivityId,
            String comment) {
    }

    public record TaskTransferRequest(
            @NotNull Long tenantId,
            @NotNull Long operatorUserId,
            @NotNull Long targetUserId,
            String comment) {
    }

    public record TaskAddSignRequest(
            @NotNull Long tenantId,
            @NotNull Long operatorUserId,
            @NotBlank String mode,
            @NotEmpty List<Long> additionalUserIds,
            String comment) {
    }

    public record ResubmitRequest(
            @NotNull Long tenantId,
            @NotNull Long applicantUserId,
            @NotBlank String justification,
            Integer durationHours) {
    }

    public record CancelRequest(
            @NotNull Long tenantId,
            @NotNull Long applicantUserId,
            String reason) {
    }

    public record WorkflowInstanceDto(
            String id,
            String tenantId,
            String processInstanceId,
            String processDefinitionId,
            String workflowKey,
            int workflowVersion,
            String businessKey,
            String requestType,
            String applicantUserId,
            String targetId,
            String targetName,
            String justification,
            int durationHours,
            String status,
            Instant startedAt,
            Instant completedAt) {

        public static WorkflowInstanceDto from(WorkflowInstanceExt e) {
            return new WorkflowInstanceDto(
                    Long.toUnsignedString(e.id()),
                    Long.toUnsignedString(e.tenantId()),
                    e.processInstanceId(),
                    e.processDefinitionId(),
                    e.workflowKey(),
                    e.workflowVersion(),
                    e.businessKey(),
                    e.requestType(),
                    Long.toUnsignedString(e.applicantUserId()),
                    Long.toUnsignedString(e.targetId()),
                    e.targetName(),
                    e.justification(),
                    e.durationHours(),
                    e.status().name(),
                    e.startedAt(),
                    e.completedAt());
        }
    }

    public record WorkflowActionLogDto(
            String id,
            String processInstanceId,
            String businessKey,
            String taskId,
            String activityId,
            String activityName,
            String actionType,
            String operatorUserId,
            String targetUserId,
            String comment,
            String detailJson,
            Instant createdAt) {

        public static WorkflowActionLogDto from(WorkflowActionLog l) {
            return new WorkflowActionLogDto(
                    Long.toUnsignedString(l.id()),
                    l.processInstanceId(),
                    l.businessKey(),
                    l.taskId(),
                    l.activityId(),
                    l.activityName(),
                    l.actionType(),
                    Long.toUnsignedString(l.operatorUserId()),
                    l.targetUserId() == null ? null : Long.toUnsignedString(l.targetUserId()),
                    l.comment(),
                    l.detailJson(),
                    l.createdAt());
        }
    }

    public record WorkflowCcDto(
            String id,
            String processInstanceId,
            String businessKey,
            String activityId,
            String activityName,
            String ccUserId,
            String readStatus,
            Instant readAt,
            Instant createdAt) {

        public static WorkflowCcDto from(WorkflowCcRecord r) {
            return new WorkflowCcDto(
                    Long.toUnsignedString(r.id()),
                    r.processInstanceId(),
                    r.businessKey(),
                    r.activityId(),
                    r.activityName(),
                    Long.toUnsignedString(r.ccUserId()),
                    r.readStatus(),
                    r.readAt(),
                    r.createdAt());
        }
    }

    public record InstanceDetailDto(
            WorkflowInstanceDto instance,
            List<WorkflowActionLogDto> actionLogs,
            String bpmnXml,
            WorkflowHighlightData highlight) {

        public static InstanceDetailDto from(QueryWorkflowWorkbenchUseCase.InstanceDetailView view) {
            return new InstanceDetailDto(
                    WorkflowInstanceDto.from(view.instance()),
                    view.actionLogs().stream().map(WorkflowActionLogDto::from).toList(),
                    view.bpmnXml(),
                    view.highlight());
        }
    }
}
