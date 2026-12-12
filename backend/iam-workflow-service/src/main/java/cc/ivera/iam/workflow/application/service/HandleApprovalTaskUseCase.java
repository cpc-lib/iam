package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.AddSignMode;
import cc.ivera.iam.workflow.domain.model.ReturnTargetType;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;
import cc.ivera.iam.workflow.domain.model.WorkflowCallbackOutbox;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceExt;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public class HandleApprovalTaskUseCase {

    private final FlowableEnginePort flowableEnginePort;
    private final WorkflowInstanceExtRepository instanceExtRepository;
    private final WorkflowActionLogRepository actionLogRepository;
    private final WorkflowCallbackOutboxRepository outboxRepository;
    private final DispatchWorkflowCallbackUseCase callbackDispatcher;
    private final PositiveIdGenerator idGenerator;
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
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.outboxRepository = Objects.requireNonNull(outboxRepository);
        this.callbackDispatcher = callbackDispatcher;
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(rollbackFor = Exception.class)
    public FlowableEnginePort.TaskOperationResult approveTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            String comment) {
        FlowableEnginePort.TaskContext ctx = requireAssignedTask(tenantId, taskId, operatorUserId, true);
        String resolvedComment = (comment == null || comment.isBlank()) ? "同意" : comment.trim();
        FlowableEnginePort.TaskOperationResult result = flowableEnginePort.approveTask(
                tenantId, taskId, operatorUserId, resolvedComment);

        Instant now = clock.instant();
        String actionType = "PENDING".equalsIgnoreCase(ctx.delegationState()) ? "RESOLVE_ADD_SIGN" : "APPROVE";
        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                ctx.processInstanceId(),
                ctx.businessKey(),
                taskId,
                ctx.activityId(),
                ctx.activityName(),
                actionType,
                operatorUserId,
                null,
                resolvedComment,
                null,
                now));

        if (result.processCompleted()) {
            WorkflowInstanceStatus finalStatus = "REJECTED".equals(result.finalStatus())
                    ? WorkflowInstanceStatus.REJECTED
                    : WorkflowInstanceStatus.APPROVED;
            finalizeInstanceAndCallback(tenantId, ctx.processInstanceId(), ctx.businessKey(),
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
        FlowableEnginePort.TaskContext ctx = requireAssignedTask(tenantId, taskId, operatorUserId, true);
        String resolvedComment = (comment == null || comment.isBlank()) ? "驳回" : comment.trim();
        FlowableEnginePort.TaskOperationResult result = flowableEnginePort.rejectTask(
                tenantId, taskId, operatorUserId, resolvedComment);

        Instant now = clock.instant();
        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                ctx.processInstanceId(),
                ctx.businessKey(),
                taskId,
                ctx.activityId(),
                ctx.activityName(),
                "REJECT",
                operatorUserId,
                null,
                resolvedComment,
                null,
                now));

        if (result.processCompleted()) {
            finalizeInstanceAndCallback(tenantId, ctx.processInstanceId(), ctx.businessKey(),
                    WorkflowInstanceStatus.REJECTED, operatorUserId, resolvedComment, now);
        }
        return result;
    }

    public List<FlowableEnginePort.ReturnableNode> listReturnableNodes(long tenantId, String taskId) {
        return flowableEnginePort.listReturnableNodes(tenantId, taskId);
    }

    public List<FlowableEnginePort.ReturnableNode> listReturnableNodes(
            long tenantId, String taskId, long operatorUserId) {
        requireAssignedTask(tenantId, taskId, operatorUserId, false);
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
        FlowableEnginePort.TaskContext ctx = requireAssignedTask(tenantId, taskId, operatorUserId, true);
        if (ctx.nodeExtension() != null && !ctx.nodeExtension().allowReturn()) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: return is disabled on this node");
        }
        String resolvedComment = (comment == null || comment.isBlank()) ? "退回处理" : comment.trim();
        FlowableEnginePort.TaskOperationResult result = flowableEnginePort.returnTask(
                tenantId, taskId, operatorUserId, targetType, targetActivityId, resolvedComment);

        Instant now = clock.instant();
        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                ctx.processInstanceId(),
                ctx.businessKey(),
                taskId,
                ctx.activityId(),
                ctx.activityName(),
                "RETURN",
                operatorUserId,
                null,
                resolvedComment,
                "{\"targetType\":\"" + targetType.name() + "\",\"targetActivityId\":\""
                        + (targetActivityId == null ? "" : targetActivityId) + "\"}",
                now));

        if (targetType == ReturnTargetType.APPLICANT) {
            instanceExtRepository.updateStatus(
                    tenantId, ctx.processInstanceId(), WorkflowInstanceStatus.RETURNED_FOR_REVISION, null);
            enqueueAndDispatchCallback(tenantId, ctx.processInstanceId(), ctx.businessKey(),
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
        FlowableEnginePort.TaskContext ctx = requireAssignedTask(tenantId, taskId, operatorUserId, true);
        if (ctx.nodeExtension() != null && !ctx.nodeExtension().allowTransfer()) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: transfer is disabled on this node");
        }
        if (targetUserId == ctx.applicantUserId()) {
            throw new IllegalStateException("IAM_APPROVAL_SELF_FORBIDDEN: cannot transfer approval task to applicant");
        }
        if (targetUserId == operatorUserId) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: cannot transfer task to self");
        }
        String resolvedComment = (comment == null || comment.isBlank()) ? "转办处理" : comment.trim();
        flowableEnginePort.transferTask(tenantId, taskId, operatorUserId, targetUserId, resolvedComment);

        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                ctx.processInstanceId(),
                ctx.businessKey(),
                taskId,
                ctx.activityId(),
                ctx.activityName(),
                "TRANSFER",
                operatorUserId,
                targetUserId,
                resolvedComment,
                null,
                clock.instant()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void addSignTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            AddSignMode mode,
            List<Long> additionalUserIds,
            String comment) {
        FlowableEnginePort.TaskContext ctx = requireAssignedTask(tenantId, taskId, operatorUserId, true);
        if (ctx.nodeExtension() != null && !ctx.nodeExtension().allowAddSign()) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: add-sign is disabled on this node");
        }
        if (additionalUserIds == null || additionalUserIds.isEmpty()) {
            throw new IllegalArgumentException("additionalUserIds must not be empty");
        }
        if (additionalUserIds.size() > 20) {
            throw new IllegalArgumentException("additionalUserIds must not exceed 20 users");
        }
        if (mode == AddSignMode.BEFORE && additionalUserIds.size() != 1) {
            throw new IllegalArgumentException("BEFORE add-sign requires exactly 1 additional user");
        }
        for (Long uid : additionalUserIds) {
            if (uid == null || uid <= 0) {
                throw new IllegalArgumentException("additionalUserIds must contain positive ids");
            }
            if (uid == ctx.applicantUserId()) {
                throw new IllegalStateException("IAM_APPROVAL_SELF_FORBIDDEN: cannot add applicant as approver");
            }
        }
        String resolvedComment = (comment == null || comment.isBlank())
                ? (mode == AddSignMode.BEFORE ? "前加签" : "后加签")
                : comment.trim();
        flowableEnginePort.addSignTask(tenantId, taskId, operatorUserId, mode, additionalUserIds, resolvedComment);

        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                ctx.processInstanceId(),
                ctx.businessKey(),
                taskId,
                ctx.activityId(),
                ctx.activityName(),
                mode == AddSignMode.BEFORE ? "BEFORE_ADD_SIGN" : "AFTER_ADD_SIGN",
                operatorUserId,
                additionalUserIds.get(0),
                resolvedComment,
                "{\"mode\":\"" + mode.name() + "\",\"additionalUserIds\":" + additionalUserIds + "}",
                clock.instant()));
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
        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                ext.processInstanceId(),
                businessKey,
                null,
                "applicantRevise",
                "发起人修改重提",
                "RESUBMIT",
                applicantUserId,
                null,
                justification,
                null,
                now));
        enqueueAndDispatchCallback(tenantId, ext.processInstanceId(), businessKey,
                "IN_PROGRESS", applicantUserId, justification, now);
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelByBusinessKey(
            long tenantId,
            String businessKey,
            long applicantUserId,
            String reason) {
        WorkflowInstanceExt ext = instanceExtRepository.findByBusinessKey(tenantId, businessKey)
                .orElseThrow(() -> new IllegalArgumentException("Workflow instance not found"));
        if (ext.applicantUserId() != applicantUserId) {
            throw new IllegalStateException("IAM_APPROVAL_APPLICANT_ONLY: only applicant can cancel");
        }
        if (ext.status() == WorkflowInstanceStatus.APPROVED
                || ext.status() == WorkflowInstanceStatus.REJECTED
                || ext.status() == WorkflowInstanceStatus.CANCELLED) {
            throw new IllegalStateException("IAM_APPROVAL_ALREADY_DECIDED: workflow is already terminal");
        }
        String resolvedReason = (reason == null || reason.isBlank()) ? "申请人撤回" : reason.trim();
        flowableEnginePort.cancelProcess(tenantId, ext.processInstanceId(), applicantUserId, resolvedReason);

        Instant now = clock.instant();
        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                ext.processInstanceId(),
                businessKey,
                null,
                "cancel",
                "撤回申请",
                "CANCEL",
                applicantUserId,
                null,
                resolvedReason,
                null,
                now));
        finalizeInstanceAndCallback(tenantId, ext.processInstanceId(), businessKey,
                WorkflowInstanceStatus.CANCELLED, applicantUserId, resolvedReason, now);
    }

    private FlowableEnginePort.TaskContext requireAssignedTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            boolean forbidApplicantSelfApproval) {
        FlowableEnginePort.TaskContext ctx = flowableEnginePort.getActiveTask(tenantId, taskId);
        if (ctx == null) {
            throw new IllegalArgumentException("Approval task not found or already completed");
        }
        String operatorStr = Long.toUnsignedString(operatorUserId);
        if (!operatorStr.equals(ctx.assigneeUserId())) {
            throw new IllegalStateException("IAM_APPROVAL_TASK_NOT_ASSIGNED: task is not assigned to current user");
        }
        if (forbidApplicantSelfApproval
                && !"APPLICANT_REVISE".equalsIgnoreCase(ctx.nodeExtension() == null ? null : ctx.nodeExtension().nodeType())
                && ctx.applicantUserId() == operatorUserId) {
            throw new IllegalStateException("IAM_APPROVAL_SELF_FORBIDDEN: applicant cannot approve own request");
        }
        return ctx;
    }

    private void finalizeInstanceAndCallback(
            long tenantId,
            String processInstanceId,
            String businessKey,
            WorkflowInstanceStatus status,
            Long operatorUserId,
            String comment,
            Instant now) {
        instanceExtRepository.updateStatus(tenantId, processInstanceId, status, now);
        enqueueAndDispatchCallback(tenantId, processInstanceId, businessKey, status.name(), operatorUserId, comment, now);
    }

    private void enqueueAndDispatchCallback(
            long tenantId,
            String processInstanceId,
            String businessKey,
            String status,
            Long operatorUserId,
            String comment,
            Instant now) {
        String idempotencyKey = "wf-cb-" + processInstanceId + "-" + status + "-" + now.toEpochMilli();
        WorkflowCallbackOutbox outbox = new WorkflowCallbackOutbox(
                idGenerator.nextId(),
                tenantId,
                idempotencyKey,
                processInstanceId,
                businessKey,
                status,
                operatorUserId,
                comment,
                "PENDING",
                0,
                now,
                null,
                now,
                now);
        outboxRepository.save(outbox);
        if (callbackDispatcher != null) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        callbackDispatcher.dispatchSingle(outbox);
                    }
                });
            } else {
                callbackDispatcher.dispatchSingle(outbox);
            }
        }
    }
}
