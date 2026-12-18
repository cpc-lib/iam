package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.workflow.domain.model.AddSignMode;

import java.util.List;
import java.util.Objects;

/**
 * 审批任务操作前的守卫：任务归属校验与节点级动作开关（退回/转办/加签）校验。
 */
public final class ApprovalTaskGuard {

    private final FlowableEnginePort flowableEnginePort;

    public ApprovalTaskGuard(FlowableEnginePort flowableEnginePort) {
        this.flowableEnginePort = Objects.requireNonNull(
                flowableEnginePort, "flowableEnginePort must not be null");
    }

    public FlowableEnginePort.TaskContext requireAssignedTask(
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

    public void requireReturnAllowed(FlowableEnginePort.TaskContext ctx) {
        if (ctx.nodeExtension() != null && !ctx.nodeExtension().allowReturn()) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: return is disabled on this node");
        }
    }

    public void requireTransferAllowed(
            FlowableEnginePort.TaskContext ctx,
            long operatorUserId,
            long targetUserId) {
        if (ctx.nodeExtension() != null && !ctx.nodeExtension().allowTransfer()) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: transfer is disabled on this node");
        }
        if (targetUserId == ctx.applicantUserId()) {
            throw new IllegalStateException("IAM_APPROVAL_SELF_FORBIDDEN: cannot transfer approval task to applicant");
        }
        if (targetUserId == operatorUserId) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: cannot transfer task to self");
        }
    }

    public void requireAddSignAllowed(
            FlowableEnginePort.TaskContext ctx,
            AddSignMode mode,
            List<Long> additionalUserIds) {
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
    }
}
