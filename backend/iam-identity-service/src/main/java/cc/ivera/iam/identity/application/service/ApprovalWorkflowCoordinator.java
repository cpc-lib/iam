package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.ApprovalStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;

import java.time.Instant;
import java.util.List;

/**
 * 审批单与 iam-workflow-service 的解耦点：只把命令写入本地 Outbox，绝不在请求线程内做同步 HTTP 调用
 * （SPEC §5.4）。事件由 relay 异步投递，结果经工作流回调或本地回填收敛。
 */
public final class ApprovalWorkflowCoordinator {

    private final ApprovalWorkflowOutboxPort outboxPort;
    private final UserRepository userRepository;
    private final UserDepartmentRepository userDepartmentRepository;
    private final boolean strictWorkflowRequired;

    public ApprovalWorkflowCoordinator(
            ApprovalWorkflowOutboxPort outboxPort,
            UserRepository userRepository,
            boolean strictWorkflowRequired) {
        this(outboxPort, userRepository, null, strictWorkflowRequired);
    }

    public ApprovalWorkflowCoordinator(
            ApprovalWorkflowOutboxPort outboxPort,
            UserRepository userRepository,
            UserDepartmentRepository userDepartmentRepository,
            boolean strictWorkflowRequired) {
        this.outboxPort = outboxPort;
        this.userRepository = userRepository;
        this.userDepartmentRepository = userDepartmentRepository;
        this.strictWorkflowRequired = strictWorkflowRequired;
    }

    /**
     * 提交前写入发起事件；未接入工作流投递时返回本地 PENDING 审批，严格模式下直接 Fail-Closed。
     */
    public ApprovalStatus beginSubmit(
            long tenantId,
            long requestId,
            long applicantUserId,
            Long requestedApplicantDepartmentId,
            ApprovalRequestType requestType,
            long targetId,
            String targetName,
            String justification,
            int durationHours,
            Instant occurredAt) {
        Long applicantDepartmentId = null;
        Long applicantPositionId = null;

        if (requestedApplicantDepartmentId != null) {
            if (requestedApplicantDepartmentId <= 0) {
                throw UserAssignmentException.badRequest(
                        UserAssignmentException.CODE_INVALID_REQUEST,
                        "applicantDepartmentId must be positive");
            }
            if (userDepartmentRepository != null) {
                List<UserDepartmentAssignment> activeAssignments = userDepartmentRepository.listByUser(
                        tenantId, applicantUserId, false, occurredAt);
                UserDepartmentAssignment matched = activeAssignments.stream()
                        .filter(a -> a.departmentId() == requestedApplicantDepartmentId)
                        .findFirst()
                        .orElseThrow(() -> UserAssignmentException.forbidden(
                                UserAssignmentException.CODE_APPROVAL_DEPT_NOT_ASSIGNED,
                                "applicant does not hold an active assignment in department " + requestedApplicantDepartmentId));
                applicantDepartmentId = matched.departmentId();
                applicantPositionId = matched.positionId();
            } else if (userRepository != null) {
                User applicant = userRepository.findById(tenantId, applicantUserId).orElse(null);
                if (applicant == null || !requestedApplicantDepartmentId.equals(applicant.departmentId())) {
                    throw UserAssignmentException.forbidden(
                            UserAssignmentException.CODE_APPROVAL_DEPT_NOT_ASSIGNED,
                            "applicant does not hold an active assignment in department " + requestedApplicantDepartmentId);
                }
                applicantDepartmentId = applicant.departmentId();
                applicantPositionId = applicant.positionId();
            } else {
                throw UserAssignmentException.forbidden(
                        UserAssignmentException.CODE_APPROVAL_DEPT_NOT_ASSIGNED,
                        "unable to verify applicant department assignment");
            }
        } else {
            if (userDepartmentRepository != null) {
                List<UserDepartmentAssignment> activeAssignments = userDepartmentRepository.listByUser(
                        tenantId, applicantUserId, false, occurredAt);
                UserDepartmentAssignment primary = activeAssignments.stream()
                        .filter(UserDepartmentAssignment::primary)
                        .findFirst()
                        .orElse(null);
                if (primary != null) {
                    applicantDepartmentId = primary.departmentId();
                    applicantPositionId = primary.positionId();
                }
            }
            if (applicantDepartmentId == null && userRepository != null) {
                User applicant = userRepository.findById(tenantId, applicantUserId).orElse(null);
                if (applicant != null) {
                    applicantDepartmentId = applicant.departmentId();
                    applicantPositionId = applicant.positionId();
                }
            }
        }

        if (outboxPort == null) {
            if (strictWorkflowRequired) {
                throw new IllegalStateException(
                        "IAM_WORKFLOW_ENGINE_UNAVAILABLE: approval workflow dispatch is not configured");
            }
            return ApprovalStatus.PENDING;
        }
        outboxPort.appendSubmit(
                new ApprovalWorkflowOutboxPort.SubmitCommand(
                        tenantId,
                        requestId,
                        applicantUserId,
                        applicantDepartmentId,
                        applicantPositionId,
                        requestType,
                        targetId,
                        targetName.trim(),
                        justification.trim(),
                        durationHours,
                        1L),
                occurredAt);
        return ApprovalStatus.SUBMITTING;
    }

    public ApprovalStatus beginSubmit(
            long tenantId,
            long requestId,
            long applicantUserId,
            ApprovalRequestType requestType,
            long targetId,
            String targetName,
            String justification,
            int durationHours,
            Instant occurredAt) {
        return beginSubmit(
                tenantId, requestId, applicantUserId, null, requestType,
                targetId, targetName, justification, durationHours, occurredAt);
    }

    public void appendCancel(
            long tenantId,
            long requestId,
            long applicantUserId,
            String reason,
            long aggregateVersion,
            Instant occurredAt) {
        if (outboxPort != null) {
            outboxPort.appendCancel(
                    new ApprovalWorkflowOutboxPort.CancelCommand(
                            tenantId, requestId, applicantUserId, reason, aggregateVersion),
                    occurredAt);
        }
    }

    public void appendResubmit(
            long tenantId,
            long requestId,
            long applicantUserId,
            String justification,
            int durationHours,
            long aggregateVersion,
            Instant occurredAt) {
        if (outboxPort != null) {
            outboxPort.appendResubmit(
                    new ApprovalWorkflowOutboxPort.ResubmitCommand(
                            tenantId, requestId, applicantUserId, justification, durationHours, aggregateVersion),
                    occurredAt);
        }
    }
}
