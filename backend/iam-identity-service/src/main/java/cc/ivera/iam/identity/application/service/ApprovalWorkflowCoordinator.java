package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.ApprovalStatus;
import cc.ivera.iam.identity.domain.model.User;

/**
 * 审批单与 iam-workflow-service 的交互：发起、重提、撤销及本地落库失败时的补偿取消。
 */
public final class ApprovalWorkflowCoordinator {

    private final ApprovalWorkflowClientPort workflowClientPort;
    private final UserRepository userRepository;
    private final boolean strictWorkflowRequired;

    public ApprovalWorkflowCoordinator(
            ApprovalWorkflowClientPort workflowClientPort,
            UserRepository userRepository,
            boolean strictWorkflowRequired) {
        this.workflowClientPort = workflowClientPort;
        this.userRepository = userRepository;
        this.strictWorkflowRequired = strictWorkflowRequired;
    }

    /**
     * 工作流发起结果；未接入工作流引擎时保持本地 PENDING 审批。
     */
    public record WorkflowStartOutcome(
            String processInstanceId,
            String workflowKey,
            Integer workflowVersion,
            ApprovalStatus initialStatus) {
    }

    public WorkflowStartOutcome start(
            long tenantId,
            long requestId,
            long applicantUserId,
            ApprovalRequestType requestType,
            long targetId,
            String targetName,
            String justification,
            int durationHours) {
        if (strictWorkflowRequired && workflowClientPort == null) {
            throw new IllegalStateException("IAM_WORKFLOW_ENGINE_UNAVAILABLE: approval workflow engine client is not configured");
        }
        if (workflowClientPort == null) {
            return new WorkflowStartOutcome(null, null, null, ApprovalStatus.PENDING);
        }
        Long applicantDeptId = null;
        Long applicantPosId = null;
        if (userRepository != null) {
            User applicant = userRepository.findById(tenantId, applicantUserId).orElse(null);
            if (applicant != null) {
                applicantDeptId = applicant.departmentId();
                applicantPosId = applicant.positionId();
            }
        }
        ApprovalWorkflowClientPort.WorkflowStartResult started = workflowClientPort.startWorkflow(
                new ApprovalWorkflowClientPort.WorkflowStartCommand(
                        tenantId,
                        requestId,
                        applicantUserId,
                        applicantDeptId,
                        applicantPosId,
                        requestType,
                        targetId,
                        targetName.trim(),
                        justification.trim(),
                        durationHours));
        return new WorkflowStartOutcome(
                started.processInstanceId(),
                started.workflowKey(),
                started.workflowVersion(),
                ApprovalStatus.IN_PROGRESS);
    }

    /**
     * 本地落库失败时补偿取消已发起的工作流实例，补偿异常挂到原始异常上。
     */
    public void compensatePersistFailure(
            long tenantId,
            long requestId,
            long applicantUserId,
            String processInstanceId,
            RuntimeException failure) {
        if (workflowClientPort != null && processInstanceId != null) {
            try {
                workflowClientPort.cancelWorkflow(
                        tenantId, requestId, applicantUserId, "LOCAL_PERSISTENCE_COMPENSATION");
            } catch (RuntimeException compensationEx) {
                failure.addSuppressed(compensationEx);
            }
        }
    }

    public void resubmitIfConfigured(
            long tenantId,
            long requestId,
            long applicantUserId,
            String justification,
            int durationHours) {
        if (workflowClientPort != null) {
            workflowClientPort.resubmitWorkflow(
                    tenantId, requestId, applicantUserId, justification, durationHours);
        }
    }

    public void cancelIfStarted(
            long tenantId,
            long requestId,
            long applicantUserId,
            String processInstanceId,
            String reason) {
        if (workflowClientPort != null && processInstanceId != null) {
            workflowClientPort.cancelWorkflow(tenantId, requestId, applicantUserId, reason);
        }
    }
}
