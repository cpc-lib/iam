package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import cc.ivera.iam.identity.application.port.out.PermissionApprovalRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.ResourceShareExecutionPort;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TeamRoleAssignmentPort;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.ApprovalStatus;
import cc.ivera.iam.identity.domain.model.PermissionApprovalRequest;
import cc.ivera.iam.identity.domain.model.SodConflictCheckResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

public class PermissionApprovalUseCase {

    private final PermissionApprovalRepository approvalRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final ApprovalRoleGuard roleGuard;
    private final ApprovalWorkflowCoordinator workflowCoordinator;
    private final ApprovalGrantExecutor grantExecutor;

    public PermissionApprovalUseCase(
            PermissionApprovalRepository approvalRepository,
            UserRoleRepository userRoleRepository,
            SodPolicyUseCase sodPolicyUseCase,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(approvalRepository, userRoleRepository, sodPolicyUseCase, idGenerator, clock, null, null, null, null, null, false);
    }

    public PermissionApprovalUseCase(
            PermissionApprovalRepository approvalRepository,
            UserRoleRepository userRoleRepository,
            SodPolicyUseCase sodPolicyUseCase,
            PositiveIdGenerator idGenerator,
            Clock clock,
            TeamRoleAssignmentPort teamRoleAssignmentPort,
            ResourceShareExecutionPort resourceShareExecutionPort) {
        this(approvalRepository, userRoleRepository, sodPolicyUseCase, idGenerator, clock,
                teamRoleAssignmentPort, resourceShareExecutionPort, null, null, null, false);
    }

    public PermissionApprovalUseCase(
            PermissionApprovalRepository approvalRepository,
            UserRoleRepository userRoleRepository,
            SodPolicyUseCase sodPolicyUseCase,
            PositiveIdGenerator idGenerator,
            Clock clock,
            TeamRoleAssignmentPort teamRoleAssignmentPort,
            ResourceShareExecutionPort resourceShareExecutionPort,
            ApprovalWorkflowClientPort workflowClientPort,
            UserRepository userRepository,
            boolean strictWorkflowRequired) {
        this(approvalRepository, userRoleRepository, sodPolicyUseCase, idGenerator, clock,
                teamRoleAssignmentPort, resourceShareExecutionPort, workflowClientPort,
                userRepository, null, strictWorkflowRequired);
    }

    public PermissionApprovalUseCase(
            PermissionApprovalRepository approvalRepository,
            UserRoleRepository userRoleRepository,
            SodPolicyUseCase sodPolicyUseCase,
            PositiveIdGenerator idGenerator,
            Clock clock,
            TeamRoleAssignmentPort teamRoleAssignmentPort,
            ResourceShareExecutionPort resourceShareExecutionPort,
            ApprovalWorkflowClientPort workflowClientPort,
            UserRepository userRepository,
            RoleRepository roleRepository,
            boolean strictWorkflowRequired) {
        this.approvalRepository = Objects.requireNonNull(approvalRepository, "approvalRepository must not be null");
        Objects.requireNonNull(userRoleRepository, "userRoleRepository must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.roleGuard = new ApprovalRoleGuard(userRoleRepository, roleRepository, sodPolicyUseCase);
        this.workflowCoordinator = new ApprovalWorkflowCoordinator(
                workflowClientPort, userRepository, strictWorkflowRequired);
        this.grantExecutor = new ApprovalGrantExecutor(
                userRoleRepository, idGenerator, teamRoleAssignmentPort, resourceShareExecutionPort);
    }

    public PermissionApprovalRequest submitRequest(
            long tenantId,
            long applicantUserId,
            ApprovalRequestType requestType,
            long targetId,
            String targetName,
            String justification,
            int durationHours) {
        Objects.requireNonNull(requestType, "requestType must not be null");
        if (targetName == null || targetName.isBlank()) {
            throw new IllegalArgumentException("targetName must not be blank");
        }
        if (justification == null || justification.isBlank()) {
            throw new IllegalArgumentException("justification must not be blank");
        }
        int resolvedDuration = durationHours <= 0 ? 168 : durationHours;

        if (requestType == ApprovalRequestType.ROLE_ASSIGN) {
            roleGuard.validateTargetRole(tenantId, targetId);
            if (roleGuard.sodPolicyEnabled()) {
                roleGuard.enforceRoleSodPolicy(tenantId, applicantUserId, targetId);
            }
        }

        long requestId = idGenerator.nextId();
        Instant now = clock.instant();

        ApprovalWorkflowCoordinator.WorkflowStartOutcome workflow =
                workflowCoordinator.start(
                        tenantId,
                        requestId,
                        applicantUserId,
                        requestType,
                        targetId,
                        targetName,
                        justification,
                        resolvedDuration);

        PermissionApprovalRequest request = new PermissionApprovalRequest(
                requestId,
                tenantId,
                applicantUserId,
                requestType,
                targetId,
                targetName.trim(),
                justification.trim(),
                resolvedDuration,
                workflow.initialStatus(),
                workflow.processInstanceId(),
                workflow.workflowKey(),
                workflow.workflowVersion(),
                null,
                null,
                null,
                1L,
                now);
        try {
            return approvalRepository.save(request);
        } catch (RuntimeException ex) {
            workflowCoordinator.compensatePersistFailure(
                    tenantId, requestId, applicantUserId, workflow.processInstanceId(), ex);
            throw ex;
        }
    }

    public List<PermissionApprovalRequest> listRequests(long tenantId, String status) {
        return approvalRepository.findByTenant(tenantId, status);
    }

    public PermissionApprovalRequest getRequest(long tenantId, long requestId) {
        return approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalArgumentException("Approval request not found"));
    }

    /**
     * Handles idempotent lifecycle callbacks from iam-workflow-service (Flowable Outbox).
     * Re-validates SoD before executing final permission grant (Fail-Closed).
     */
    @Transactional(rollbackFor = Exception.class)
    public PermissionApprovalRequest handleWorkflowCallback(
            long tenantId,
            long requestId,
            ApprovalStatus callbackStatus,
            Long approverUserId,
            String comment) {
        Objects.requireNonNull(callbackStatus, "callbackStatus must not be null");
        PermissionApprovalRequest request = approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalArgumentException("Approval request not found"));

        if (request.isTerminal()) {
            return request;
        }

        Instant now = clock.instant();
        if (callbackStatus == ApprovalStatus.RETURNED_FOR_REVISION || callbackStatus == ApprovalStatus.IN_PROGRESS) {
            approvalRepository.updateWorkflowDecision(
                    tenantId, requestId, callbackStatus, approverUserId, comment, null);
            return approvalRepository.findById(tenantId, requestId)
                    .orElseThrow(() -> new IllegalStateException("Approval request could not be reloaded"));
        }

        if (callbackStatus == ApprovalStatus.REJECTED || callbackStatus == ApprovalStatus.CANCELLED) {
            String resolvedComment = (comment == null || comment.isBlank()) ? callbackStatus.name() : comment.trim();
            approvalRepository.updateWorkflowDecision(
                    tenantId, requestId, callbackStatus, approverUserId, resolvedComment, now);
            return approvalRepository.findById(tenantId, requestId)
                    .orElseThrow(() -> new IllegalStateException("Approval request could not be reloaded"));
        }

        if (callbackStatus == ApprovalStatus.APPROVED) {
            if (request.requestType() == ApprovalRequestType.ROLE_ASSIGN) {
                roleGuard.validateTargetRole(tenantId, request.targetId());
                if (roleGuard.sodPolicyEnabled()) {
                    SodConflictCheckResult check = roleGuard.checkRoleSod(
                            tenantId, request.applicantUserId(), request.targetId());
                    if (check.violated()) {
                        String blockedComment = "IAM_SOD_CONFLICT_VIOLATION: Blocked at final grant ["
                                + check.violatedPolicyCode() + " - " + check.violatedPolicyName() + "]";
                        approvalRepository.updateWorkflowDecision(
                                tenantId, requestId, ApprovalStatus.GRANT_BLOCKED_SOD, approverUserId, blockedComment, now);
                        return approvalRepository.findById(tenantId, requestId)
                                .orElseThrow(() -> new IllegalStateException("Approval request could not be reloaded"));
                    }
                }
            }

            String resolvedComment = (comment == null || comment.isBlank()) ? "Approved" : comment.trim();
            if (!approvalRepository.updateWorkflowDecision(
                    tenantId, requestId, ApprovalStatus.APPROVED, approverUserId, resolvedComment, now)) {
                return approvalRepository.findById(tenantId, requestId)
                        .orElseThrow(() -> new IllegalStateException("Approval request could not be reloaded"));
            }
            grantExecutor.execute(tenantId, request, now);
            return approvalRepository.findById(tenantId, requestId)
                    .orElseThrow(() -> new IllegalStateException("Approved request could not be reloaded"));
        }

        throw new IllegalArgumentException("Unsupported workflow callback status: " + callbackStatus);
    }

    public PermissionApprovalRequest resubmitRequest(
            long tenantId,
            long requestId,
            long applicantUserId,
            String justification,
            int durationHours) {
        if (justification == null || justification.isBlank()) {
            throw new IllegalArgumentException("justification must not be blank");
        }
        PermissionApprovalRequest request = approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalArgumentException("Approval request not found"));
        if (request.applicantUserId() != applicantUserId) {
            throw new IllegalStateException("IAM_APPROVAL_APPLICANT_ONLY: only applicant can resubmit");
        }
        if (request.status() != ApprovalStatus.RETURNED_FOR_REVISION) {
            throw new IllegalStateException("IAM_APPROVAL_INVALID_STATUS: request is not returned for revision");
        }
        int resolvedDuration = durationHours <= 0 ? request.durationHours() : durationHours;
        if (request.requestType() == ApprovalRequestType.ROLE_ASSIGN && roleGuard.sodPolicyEnabled()) {
            roleGuard.enforceRoleSodPolicy(tenantId, applicantUserId, request.targetId());
        }
        workflowCoordinator.resubmitIfConfigured(
                tenantId, requestId, applicantUserId, justification.trim(), resolvedDuration);
        if (!approvalRepository.updateRevisionSubmission(tenantId, requestId, justification.trim(), resolvedDuration)) {
            throw new IllegalStateException("IAM_APPROVAL_CONFLICT: failed to resubmit request");
        }
        return approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalStateException("Resubmitted request could not be reloaded"));
    }

    public PermissionApprovalRequest cancelRequest(
            long tenantId,
            long requestId,
            long applicantUserId,
            String reason) {
        PermissionApprovalRequest request = approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalArgumentException("Approval request not found"));
        if (request.applicantUserId() != applicantUserId) {
            throw new IllegalStateException("IAM_APPROVAL_APPLICANT_ONLY: only applicant can cancel");
        }
        if (request.isTerminal()) {
            throw new IllegalStateException("IAM_APPROVAL_ALREADY_DECIDED: request is already terminal");
        }
        workflowCoordinator.cancelIfStarted(
                tenantId, requestId, applicantUserId, request.processInstanceId(), reason);
        Instant now = clock.instant();
        String resolvedReason = (reason == null || reason.isBlank()) ? "Cancelled by applicant" : reason.trim();
        approvalRepository.updateWorkflowDecision(
                tenantId, requestId, ApprovalStatus.CANCELLED, applicantUserId, resolvedReason, now);
        return approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalStateException("Cancelled request could not be reloaded"));
    }

    @Transactional(rollbackFor = Exception.class)
    public PermissionApprovalRequest approveRequest(
            long tenantId,
            long requestId,
            long approverUserId,
            String comment) {
        PermissionApprovalRequest request = approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalArgumentException("Approval request not found"));
        if (request.processInstanceId() != null) {
            throw new IllegalStateException("IAM_APPROVAL_MANAGED_BY_WORKFLOW: use /api/v1/workflow/tasks/{taskId}/approve");
        }
        if (request.status() != ApprovalStatus.PENDING) {
            throw new IllegalStateException("IAM_APPROVAL_ALREADY_DECIDED: request is not in PENDING status");
        }
        if (request.applicantUserId() == approverUserId) {
            throw new IllegalStateException("IAM_APPROVAL_SELF_FORBIDDEN: applicant cannot approve own request");
        }

        Instant now = clock.instant();
        if (request.requestType() == ApprovalRequestType.ROLE_ASSIGN) {
            roleGuard.validateTargetRole(tenantId, request.targetId());
            if (roleGuard.sodPolicyEnabled()) {
                roleGuard.enforceRoleSodPolicy(tenantId, request.applicantUserId(), request.targetId());
            }
        }

        String resolvedComment = (comment == null || comment.isBlank()) ? "Approved" : comment.trim();
        if (!approvalRepository.updateDecision(
                tenantId, requestId, ApprovalStatus.APPROVED, approverUserId, resolvedComment, now)) {
            throw new IllegalStateException("IAM_APPROVAL_CONFLICT: failed to transition approval status");
        }
        grantExecutor.execute(tenantId, request, now);
        return approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalStateException("Approved request could not be reloaded"));
    }

    public PermissionApprovalRequest rejectRequest(
            long tenantId,
            long requestId,
            long approverUserId,
            String comment) {
        PermissionApprovalRequest request = approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalArgumentException("Approval request not found"));
        if (request.processInstanceId() != null) {
            throw new IllegalStateException("IAM_APPROVAL_MANAGED_BY_WORKFLOW: use /api/v1/workflow/tasks/{taskId}/reject");
        }
        if (request.status() != ApprovalStatus.PENDING) {
            throw new IllegalStateException("IAM_APPROVAL_ALREADY_DECIDED: request is not in PENDING status");
        }
        Instant now = clock.instant();
        String resolvedComment = (comment == null || comment.isBlank()) ? "Rejected" : comment.trim();
        if (!approvalRepository.updateDecision(
                tenantId, requestId, ApprovalStatus.REJECTED, approverUserId, resolvedComment, now)) {
            throw new IllegalStateException("IAM_APPROVAL_CONFLICT: failed to transition approval status");
        }
        return approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalStateException("Rejected request could not be reloaded"));
    }
}
