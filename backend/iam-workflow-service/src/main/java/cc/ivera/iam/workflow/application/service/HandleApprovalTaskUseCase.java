package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.AddSignMode;
import cc.ivera.iam.workflow.domain.model.ReturnTargetType;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceExt;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class HandleApprovalTaskUseCase {

    private final FlowableEnginePort flowableEnginePort;
    private final WorkflowInstanceExtRepository instanceExtRepository;
    private final ApprovalTaskGuard taskGuard;
    private final WorkflowActionLogRecorder actionLogRecorder;
    private final WorkflowCallbackNotifier callbackNotifier;
    private final Clock clock;

    public HandleApprovalTaskUseCase(
            FlowableEnginePort flowableEnginePort,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowActionLogRepository actionLogRepository,
            WorkflowCallbackOutboxRepository outboxRepository,
            DispatchWorkflowCallbackUseCase callbackDispatcher,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.flowableEnginePort = Objects.requireNonNull(flowableEnginePort);
        this.instanceExtRepository = Objects.requireNonNull(instanceExtRepository);
        this.taskGuard = new ApprovalTaskGuard(flowableEnginePort);
        this.actionLogRecorder = new WorkflowActionLogRecorder(actionLogRepository, idGenerator);
        this.callbackNotifier = new WorkflowCallbackNotifier(
                instanceExtRepository, outboxRepository, callbackDispatcher, idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(rollbackFor = Exception.class)
    public FlowableEnginePort.TaskOperationResult approveTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            String comment) {
        FlowableEnginePort.TaskContext ctx = taskGuard.requireAssignedTask(
                tenantId, taskId, operatorUserId, true);
        String resolvedComment = (comment == null || comment.isBlank()) ? "同意" : comment.trim();
        FlowableEnginePort.TaskOperationResult result = flowableEnginePort.approveTask(
                tenantId, taskId, operatorUserId, resolvedComment);

        Instant now = clock.instant();
        String actionType = "PENDING".equalsIgnoreCase(ctx.delegationState()) ? "RESOLVE_ADD_SIGN" : "APPROVE";
        actionLogRecorder.recordTaskAction(tenantId, ctx, taskId, actionType,
                operatorUserId, null, resolvedComment, null, now);

        if (result.processCompleted()) {
            WorkflowInstanceStatus finalStatus = "REJECTED".equals(result.finalStatus())
                    ? WorkflowInstanceStatus.REJECTED
                    : WorkflowInstanceStatus.APPROVED;
            callbackNotifier.finalizeInstance(tenantId, ctx.processInstanceId(), ctx.businessKey(),
                    finalStatus, operatorUserId, resolvedComment, now);
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public FlowableEnginePort.TaskOperationResult rejectTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            String comment) {
        FlowableEnginePort.TaskContext ctx = taskGuard.requireAssignedTask(
                tenantId, taskId, operatorUserId, true);
        String resolvedComment = (comment == null || comment.isBlank()) ? "驳回" : comment.trim();
        FlowableEnginePort.TaskOperationResult result = flowableEnginePort.rejectTask(
                tenantId, taskId, operatorUserId, resolvedComment);

        Instant now = clock.instant();
        actionLogRecorder.recordTaskAction(tenantId, ctx, taskId, "REJECT",
                operatorUserId, null, resolvedComment, null, now);

        if (result.processCompleted()) {
            callbackNotifier.finalizeInstance(tenantId, ctx.processInstanceId(), ctx.businessKey(),
                    WorkflowInstanceStatus.REJECTED, operatorUserId, resolvedComment, now);
        }
        return result;
    }

    public List<FlowableEnginePort.ReturnableNode> listReturnableNodes(long tenantId, String taskId) {
        return flowableEnginePort.listReturnableNodes(tenantId, taskId);
    }

    public List<FlowableEnginePort.ReturnableNode> listReturnableNodes(
            long tenantId, String taskId, long operatorUserId) {
        taskGuard.requireAssignedTask(tenantId, taskId, operatorUserId, false);
        return flowableEnginePort.listReturnableNodes(tenantId, taskId);
    }

    @Transactional(rollbackFor = Exception.class)
    public FlowableEnginePort.TaskOperationResult returnTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            ReturnTargetType targetType,
            String targetActivityId,
            String comment) {
        FlowableEnginePort.TaskContext ctx = taskGuard.requireAssignedTask(
                tenantId, taskId, operatorUserId, true);
        taskGuard.requireReturnAllowed(ctx);
        String resolvedComment = (comment == null || comment.isBlank()) ? "退回处理" : comment.trim();
        FlowableEnginePort.TaskOperationResult result = flowableEnginePort.returnTask(
                tenantId, taskId, operatorUserId, targetType, targetActivityId, resolvedComment);

        Instant now = clock.instant();
        String detail = "{\"targetType\":\"" + targetType.name() + "\",\"targetActivityId\":\""
                + (targetActivityId == null ? "" : targetActivityId) + "\"}";
        actionLogRecorder.recordTaskAction(tenantId, ctx, taskId, "RETURN",
                operatorUserId, null, resolvedComment, detail, now);

        if (targetType == ReturnTargetType.APPLICANT) {
            instanceExtRepository.updateStatus(
                    tenantId, ctx.processInstanceId(), WorkflowInstanceStatus.RETURNED_FOR_REVISION, null);
            callbackNotifier.notifyStatusChange(tenantId, ctx.processInstanceId(), ctx.businessKey(),
                    "RETURNED_FOR_REVISION", operatorUserId, resolvedComment, now);
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void transferTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            long targetUserId,
            String comment) {
        FlowableEnginePort.TaskContext ctx = taskGuard.requireAssignedTask(
                tenantId, taskId, operatorUserId, true);
        taskGuard.requireTransferAllowed(ctx, operatorUserId, targetUserId);
        String resolvedComment = (comment == null || comment.isBlank()) ? "转办处理" : comment.trim();
        flowableEnginePort.transferTask(tenantId, taskId, operatorUserId, targetUserId, resolvedComment);

        actionLogRecorder.recordTaskAction(tenantId, ctx, taskId, "TRANSFER",
                operatorUserId, targetUserId, resolvedComment, null, clock.instant());
    }

    @Transactional(rollbackFor = Exception.class)
    public void addSignTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            AddSignMode mode,
            List<Long> additionalUserIds,
            String comment) {
        FlowableEnginePort.TaskContext ctx = taskGuard.requireAssignedTask(
                tenantId, taskId, operatorUserId, true);
        taskGuard.requireAddSignAllowed(ctx, mode, additionalUserIds);
        String resolvedComment = (comment == null || comment.isBlank())
                ? (mode == AddSignMode.BEFORE ? "前加签" : "后加签")
                : comment.trim();
        flowableEnginePort.addSignTask(tenantId, taskId, operatorUserId, mode, additionalUserIds, resolvedComment);

        String detail = "{\"mode\":\"" + mode.name() + "\",\"additionalUserIds\":" + additionalUserIds + "}";
        actionLogRecorder.recordTaskAction(tenantId, ctx, taskId,
                mode == AddSignMode.BEFORE ? "BEFORE_ADD_SIGN" : "AFTER_ADD_SIGN",
                operatorUserId, additionalUserIds.get(0), resolvedComment, detail, clock.instant());
    }

    @Transactional(rollbackFor = Exception.class)
    public void resubmitByBusinessKey(
            long tenantId,
            String businessKey,
            long applicantUserId,
            String justification,
            int durationHours) {
        WorkflowInstanceExt ext = instanceExtRepository.findByBusinessKey(tenantId, businessKey)
                .orElseThrow(() -> new IllegalArgumentException("Workflow instance not found"));
        if (ext.applicantUserId() != applicantUserId) {
            throw new IllegalStateException("IAM_APPROVAL_APPLICANT_ONLY: only applicant can resubmit");
        }
        if (ext.status() != WorkflowInstanceStatus.RETURNED_FOR_REVISION) {
            throw new IllegalStateException("IAM_APPROVAL_INVALID_STATUS: workflow is not returned for revision");
        }
        flowableEnginePort.resubmitReturnedProcess(
                tenantId, ext.processInstanceId(), applicantUserId, justification, durationHours);
        instanceExtRepository.updateRevision(tenantId, businessKey, justification, durationHours);

        Instant now = clock.instant();
        actionLogRecorder.recordApplicantAction(tenantId, ext.processInstanceId(), businessKey,
                "applicantRevise", "发起人修改重提", "RESUBMIT", applicantUserId, justification, now);
        callbackNotifier.notifyStatusChange(tenantId, ext.processInstanceId(), businessKey,
                "IN_PROGRESS", applicantUserId, justification, now);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelByBusinessKey(
            long tenantId,
            String businessKey,
            long applicantUserId,
            String reason) {
        Optional<WorkflowInstanceExt> found = instanceExtRepository.findByBusinessKey(tenantId, businessKey);
        if (found.isEmpty()) {
            // 至少一次投递：实例尚未创建（submit 命令仍在重试）或已被清理，撤回幂等成功。
            return;
        }
        WorkflowInstanceExt ext = found.get();
        if (ext.applicantUserId() != applicantUserId) {
            throw new IllegalStateException("IAM_APPROVAL_APPLICANT_ONLY: only applicant can cancel");
        }
        if (ext.status() == WorkflowInstanceStatus.CANCELLED) {
            return;
        }
        if (ext.status() == WorkflowInstanceStatus.APPROVED
                || ext.status() == WorkflowInstanceStatus.REJECTED) {
            throw new IllegalStateException("IAM_APPROVAL_ALREADY_DECIDED: workflow is already terminal");
        }
        String resolvedReason = (reason == null || reason.isBlank()) ? "申请人撤回" : reason.trim();
        flowableEnginePort.cancelProcess(tenantId, ext.processInstanceId(), applicantUserId, resolvedReason);

        Instant now = clock.instant();
        actionLogRecorder.recordApplicantAction(tenantId, ext.processInstanceId(), businessKey,
                "cancel", "撤回申请", "CANCEL", applicantUserId, resolvedReason, now);
        callbackNotifier.finalizeInstance(tenantId, ext.processInstanceId(), businessKey,
                WorkflowInstanceStatus.CANCELLED, applicantUserId, resolvedReason, now);
    }
}
