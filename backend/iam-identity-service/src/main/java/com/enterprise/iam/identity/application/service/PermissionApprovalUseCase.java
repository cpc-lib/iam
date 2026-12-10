package com.enterprise.iam.identity.application.service;

import com.enterprise.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import com.enterprise.iam.identity.application.port.out.PermissionApprovalRepository;
import com.enterprise.iam.identity.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.identity.application.port.out.ResourceShareExecutionPort;
import com.enterprise.iam.identity.application.port.out.TeamRoleAssignmentPort;
import com.enterprise.iam.identity.application.port.out.UserRepository;
import com.enterprise.iam.identity.application.port.out.UserRoleRepository;
import com.enterprise.iam.identity.domain.model.ApprovalRequestType;
import com.enterprise.iam.identity.domain.model.ApprovalStatus;
import com.enterprise.iam.identity.domain.model.PermissionApprovalRequest;
import com.enterprise.iam.identity.domain.model.SodConflictCheckResult;
import com.enterprise.iam.identity.domain.model.User;
import com.enterprise.iam.identity.domain.model.UserRole;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class PermissionApprovalUseCase {

    private final PermissionApprovalRepository approvalRepository;
    private final UserRoleRepository userRoleRepository;
    private final SodPolicyUseCase sodPolicyUseCase;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final TeamRoleAssignmentPort teamRoleAssignmentPort;
    private final ResourceShareExecutionPort resourceShareExecutionPort;
    private final ApprovalWorkflowClientPort workflowClientPort;
    private final UserRepository userRepository;
    private final boolean strictWorkflowRequired;

    public PermissionApprovalUseCase(
            PermissionApprovalRepository approvalRepository,
            UserRoleRepository userRoleRepository,
            SodPolicyUseCase sodPolicyUseCase,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(approvalRepository, userRoleRepository, sodPolicyUseCase, idGenerator, clock, null, null, null, null, false);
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
                teamRoleAssignmentPort, resourceShareExecutionPort, null, null, false);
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
        this.approvalRepository = Objects.requireNonNull(approvalRepository, "approvalRepository must not be null");
        this.userRoleRepository = Objects.requireNonNull(userRoleRepository, "userRoleRepository must not be null");
        this.sodPolicyUseCase = sodPolicyUseCase;
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.teamRoleAssignmentPort = teamRoleAssignmentPort;
        this.resourceShareExecutionPort = resourceShareExecutionPort;
        this.workflowClientPort = workflowClientPort;
        this.userRepository = userRepository;
        this.strictWorkflowRequired = strictWorkflowRequired;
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

        if (requestType == ApprovalRequestType.ROLE_ASSIGN && sodPolicyUseCase != null) {
            enforceRoleSodPolicy(tenantId, applicantUserId, targetId);
        }

        long requestId = idGenerator.nextId();
        Instant now = clock.instant();

        String processInstanceId = null;
        String workflowKey = null;
        Integer workflowVersion = null;
        ApprovalStatus initialStatus = ApprovalStatus.PENDING;

        if (strictWorkflowRequired && workflowClientPort == null) {
            throw new IllegalStateException("IAM_WORKFLOW_ENGINE_UNAVAILABLE: approval workflow engine client is not configured");
        }

        if (workflowClientPort != null) {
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
                            resolvedDuration));
            processInstanceId = started.processInstanceId();
            workflowKey = started.workflowKey();
            workflowVersion = started.workflowVersion();
            initialStatus = ApprovalStatus.IN_PROGRESS;
        }

        PermissionApprovalRequest request = new PermissionApprovalRequest(
                requestId,
                tenantId,
                applicantUserId,
                requestType,
                targetId,
                targetName.trim(),
                justification.trim(),
                resolvedDuration,
                initialStatus,
                processInstanceId,
                workflowKey,
                workflowVersion,
                null,
                null,
                null,
                1L,
                now);
        try {
            return approvalRepository.save(request);
        } catch (RuntimeException ex) {
            if (workflowClientPort != null && processInstanceId != null) {
                try {
                    workflowClientPort.cancelWorkflow(
                            tenantId, requestId, applicantUserId, "LOCAL_PERSISTENCE_COMPENSATION");
                } catch (RuntimeException compensationEx) {
                    ex.addSuppressed(compensationEx);
                }
            }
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
            if (request.requestType() == ApprovalRequestType.ROLE_ASSIGN && sodPolicyUseCase != null) {
                SodConflictCheckResult check = checkRoleSod(tenantId, request.applicantUserId(), request.targetId());
                if (check.violated()) {
                    String blockedComment = "IAM_SOD_CONFLICT_VIOLATION: Blocked at final grant ["
                            + check.violatedPolicyCode() + " - " + check.violatedPolicyName() + "]";
                    approvalRepository.updateWorkflowDecision(
                            tenantId, requestId, ApprovalStatus.GRANT_BLOCKED_SOD, approverUserId, blockedComment, now);
                    return approvalRepository.findById(tenantId, requestId)
                            .orElseThrow(() -> new IllegalStateException("Approval request could not be reloaded"));
                }
            }

            executePermissionGrant(tenantId, request, now);
            String resolvedComment = (comment == null || comment.isBlank()) ? "Approved" : comment.trim();
            approvalRepository.updateWorkflowDecision(
                    tenantId, requestId, ApprovalStatus.APPROVED, approverUserId, resolvedComment, now);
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
        if (request.requestType() == ApprovalRequestType.ROLE_ASSIGN && sodPolicyUseCase != null) {
            enforceRoleSodPolicy(tenantId, applicantUserId, request.targetId());
        }
        if (workflowClientPort != null) {
            workflowClientPort.resubmitWorkflow(tenantId, requestId, applicantUserId, justification.trim(), resolvedDuration);
        }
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
        if (workflowClientPort != null && request.processInstanceId() != null) {
            workflowClientPort.cancelWorkflow(tenantId, requestId, applicantUserId, reason);
        }
        Instant now = clock.instant();
        String resolvedReason = (reason == null || reason.isBlank()) ? "Cancelled by applicant" : reason.trim();
        approvalRepository.updateWorkflowDecision(
                tenantId, requestId, ApprovalStatus.CANCELLED, applicantUserId, resolvedReason, now);
        return approvalRepository.findById(tenantId, requestId)
                .orElseThrow(() -> new IllegalStateException("Cancelled request could not be reloaded"));
    }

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
        if (request.requestType() == ApprovalRequestType.ROLE_ASSIGN && sodPolicyUseCase != null) {
            enforceRoleSodPolicy(tenantId, request.applicantUserId(), request.targetId());
        }
        executePermissionGrant(tenantId, request, now);

        String resolvedComment = (comment == null || comment.isBlank()) ? "Approved" : comment.trim();
        if (!approvalRepository.updateDecision(
                tenantId, requestId, ApprovalStatus.APPROVED, approverUserId, resolvedComment, now)) {
            throw new IllegalStateException("IAM_APPROVAL_CONFLICT: failed to transition approval status");
        }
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

    private void enforceRoleSodPolicy(long tenantId, long userId, long targetRoleId) {
        SodConflictCheckResult check = checkRoleSod(tenantId, userId, targetRoleId);
        if (check.violated()) {
            throw new IllegalStateException(
                    "IAM_SOD_CONFLICT_VIOLATION: Role assignment violates SoD policy ["
                            + check.violatedPolicyCode() + " - " + check.violatedPolicyName() + "]");
        }
    }

    private SodConflictCheckResult checkRoleSod(long tenantId, long userId, long targetRoleId) {
        Set<Long> candidateRoles = new LinkedHashSet<>();
        for (UserRole active : userRoleRepository.findActiveByUser(tenantId, userId)) {
            candidateRoles.add(active.roleId());
        }
        candidateRoles.add(targetRoleId);
        return sodPolicyUseCase.checkRoleConflict(tenantId, candidateRoles);
    }

    private void executePermissionGrant(long tenantId, PermissionApprovalRequest request, Instant now) {
        if (request.requestType() == ApprovalRequestType.ROLE_ASSIGN) {
            if (userRoleRepository.findActive(tenantId, request.applicantUserId(), request.targetId()).isEmpty()) {
                Instant expireTime = now.plus(Duration.ofHours(request.durationHours()));
                UserRole binding = new UserRole(
                        idGenerator.nextId(),
                        tenantId,
                        request.applicantUserId(),
                        request.targetId(),
                        UserRole.Status.ACTIVE,
                        now,
                        expireTime,
                        0L);
                userRoleRepository.save(binding);
            }
        } else if (request.requestType() == ApprovalRequestType.TEAM_ROLE_ASSIGN) {
            if (teamRoleAssignmentPort != null) {
                teamRoleAssignmentPort.assignTeamRole(
                        tenantId, request.applicantUserId(), request.targetId(), request.durationHours());
            }
        } else if (request.requestType() == ApprovalRequestType.RESOURCE_SHARE) {
            if (resourceShareExecutionPort != null) {
                resourceShareExecutionPort.grantResourceShare(
                        tenantId, request.applicantUserId(), request.targetId(), request.durationHours());
            }
        }
    }
}
