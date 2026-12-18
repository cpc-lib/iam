package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.application.port.out.PermissionApprovalRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.ApprovalStatus;
import cc.ivera.iam.identity.domain.model.AssignmentStatus;
import cc.ivera.iam.identity.domain.model.AssignmentType;
import cc.ivera.iam.identity.domain.model.PermissionApprovalRequest;
import cc.ivera.iam.identity.domain.model.SodConflictCheckResult;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;
import cc.ivera.iam.identity.domain.model.UserRole;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PermissionApprovalWorkflowUseCaseTest {

    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    @Test
    void strictModeBlocksSubmitWhenNoWorkflowDispatchIsConfigured() {
        PermissionApprovalRepository approvalRepo = mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        SodPolicyUseCase sodUseCase = mock(SodPolicyUseCase.class);

        when(userRoleRepo.findActiveByUser(1L, 10L)).thenReturn(List.of());
        when(sodUseCase.checkRoleConflict(1L, Set.of(200L))).thenReturn(SodConflictCheckResult.pass());

        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, sodUseCase, () -> 9001L, clock,
                null, null, (ApprovalWorkflowOutboxPort) null, null, true);

        assertThatThrownBy(() -> useCase.submitRequest(1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Need ops", 24))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("IAM_WORKFLOW_ENGINE_UNAVAILABLE");
        verify(approvalRepo, never()).save(any());
    }

    @Test
    void submitAppendsOutboxEventAndStoresSubmittingWithoutProcessInstanceId() {
        PermissionApprovalRepository approvalRepo = mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        SodPolicyUseCase sodUseCase = mock(SodPolicyUseCase.class);
        ApprovalWorkflowOutboxPort outboxPort = mock(ApprovalWorkflowOutboxPort.class);
        UserRepository userRepo = mock(UserRepository.class);

        when(userRoleRepo.findActiveByUser(1L, 10L)).thenReturn(List.of());
        when(sodUseCase.checkRoleConflict(1L, Set.of(200L))).thenReturn(SodConflictCheckResult.pass());
        when(userRepo.findById(1L, 10L)).thenReturn(Optional.of(
                new User(10L, 1L, "alice", "Alice", null, null, 300L, 400L, UserStatus.ACTIVE, 0, now, now)));
        when(approvalRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, sodUseCase, () -> 9001L, clock,
                null, null, outboxPort, userRepo, true);

        PermissionApprovalRequest created = useCase.submitRequest(
                1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Need ops", 48);

        assertThat(created.status()).isEqualTo(ApprovalStatus.SUBMITTING);
        assertThat(created.processInstanceId()).isNull();
        assertThat(created.workflowKey()).isNull();
        assertThat(created.workflowVersion()).isNull();
        ArgumentCaptor<ApprovalWorkflowOutboxPort.SubmitCommand> captor =
                ArgumentCaptor.forClass(ApprovalWorkflowOutboxPort.SubmitCommand.class);
        verify(outboxPort).appendSubmit(captor.capture(), eq(now));
        assertThat(captor.getValue().requestId()).isEqualTo(9001L);
        assertThat(captor.getValue().applicantDepartmentId()).isEqualTo(300L);
        assertThat(captor.getValue().applicantPositionId()).isEqualTo(400L);
        assertThat(captor.getValue().durationHours()).isEqualTo(48);
    }

    @Test
    void callbackBlocksFinalGrantWhenSecondSodCheckFails() {
        PermissionApprovalRepository approvalRepo = mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        SodPolicyUseCase sodUseCase = mock(SodPolicyUseCase.class);

        PermissionApprovalRequest inProgress = new PermissionApprovalRequest(
                9001L, 1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "FIN_APPROVER", "Need role", 48,
                ApprovalStatus.IN_PROGRESS, "proc-1001", "role_assign_flow", 1, null, null, null, 1L, now);
        PermissionApprovalRequest blocked = new PermissionApprovalRequest(
                9001L, 1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "FIN_APPROVER", "Need role", 48,
                ApprovalStatus.GRANT_BLOCKED_SOD, "proc-1001", "role_assign_flow", 1, 20L, "blocked", now, 2L, now);

        when(approvalRepo.findById(1L, 9001L)).thenReturn(Optional.of(inProgress), Optional.of(blocked));
        when(userRoleRepo.findActiveByUser(1L, 10L)).thenReturn(List.of(
                new UserRole(1L, 1L, 10L, 201L, UserRole.Status.ACTIVE, now, null, 0L)));
        when(sodUseCase.checkRoleConflict(1L, Set.of(201L, 200L)))
                .thenReturn(SodConflictCheckResult.violated("SOD-001", "Finance Maker/Checker", List.of(201L, 200L)));

        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, sodUseCase, new AtomicLong(1000L)::incrementAndGet, clock);

        PermissionApprovalRequest result = useCase.handleWorkflowCallback(1L, 9001L, ApprovalStatus.APPROVED, 20L, "LGTM");
        assertThat(result.status()).isEqualTo(ApprovalStatus.GRANT_BLOCKED_SOD);
        verify(userRoleRepo, never()).save(any());
        verify(approvalRepo).updateWorkflowDecision(eq(1L), eq(9001L), eq(ApprovalStatus.GRANT_BLOCKED_SOD), eq(20L), any(), eq(now));
    }

    @Test
    void callbackGrantsRoleWhenSecondSodCheckPasses() {
        PermissionApprovalRepository approvalRepo = mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        SodPolicyUseCase sodUseCase = mock(SodPolicyUseCase.class);

        PermissionApprovalRequest inProgress = new PermissionApprovalRequest(
                9001L, 1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Need role", 48,
                ApprovalStatus.IN_PROGRESS, "proc-1001", "role_assign_flow", 1, null, null, null, 1L, now);
        PermissionApprovalRequest approved = new PermissionApprovalRequest(
                9001L, 1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Need role", 48,
                ApprovalStatus.APPROVED, "proc-1001", "role_assign_flow", 1, 20L, "Approved", now, 2L, now);

        when(approvalRepo.findById(1L, 9001L)).thenReturn(Optional.of(inProgress), Optional.of(approved));
        when(approvalRepo.updateWorkflowDecision(
                eq(1L), eq(9001L), eq(ApprovalStatus.APPROVED), eq(20L), eq("Approved"), eq(now)))
                .thenReturn(true);
        when(userRoleRepo.findActiveByUser(1L, 10L)).thenReturn(List.of());
        when(userRoleRepo.findActive(1L, 10L, 200L)).thenReturn(Optional.empty());
        when(sodUseCase.checkRoleConflict(1L, Set.of(200L))).thenReturn(SodConflictCheckResult.pass());

        PositiveIdGenerator idGen = new AtomicLong(5000L)::incrementAndGet;
        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, sodUseCase, idGen, clock);

        PermissionApprovalRequest result = useCase.handleWorkflowCallback(1L, 9001L, ApprovalStatus.APPROVED, 20L, "Approved");
        assertThat(result.status()).isEqualTo(ApprovalStatus.APPROVED);
        verify(userRoleRepo).save(any(UserRole.class));
        verify(approvalRepo).updateWorkflowDecision(eq(1L), eq(9001L), eq(ApprovalStatus.APPROVED), eq(20L), eq("Approved"), eq(now));
    }

    @Test
    void callbackSkipsGrantWhenConcurrentTransitionAlreadyCompleted() {
        PermissionApprovalRepository approvalRepo = mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        SodPolicyUseCase sodUseCase = mock(SodPolicyUseCase.class);

        PermissionApprovalRequest inProgress = new PermissionApprovalRequest(
                9001L, 1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Need role", 48,
                ApprovalStatus.IN_PROGRESS, "proc-1001", "role_assign_flow", 1, null, null, null, 1L, now);
        PermissionApprovalRequest approved = new PermissionApprovalRequest(
                9001L, 1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Need role", 48,
                ApprovalStatus.APPROVED, "proc-1001", "role_assign_flow", 1, 20L, "Approved", now, 2L, now);

        when(approvalRepo.findById(1L, 9001L)).thenReturn(Optional.of(inProgress), Optional.of(approved));
        when(approvalRepo.updateWorkflowDecision(
                eq(1L), eq(9001L), eq(ApprovalStatus.APPROVED), eq(20L), eq("Approved"), eq(now)))
                .thenReturn(false);
        when(userRoleRepo.findActiveByUser(1L, 10L)).thenReturn(List.of());
        when(sodUseCase.checkRoleConflict(1L, Set.of(200L))).thenReturn(SodConflictCheckResult.pass());

        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, sodUseCase, new AtomicLong(5000L)::incrementAndGet, clock);

        PermissionApprovalRequest result = useCase.handleWorkflowCallback(1L, 9001L, ApprovalStatus.APPROVED, 20L, "Approved");
        assertThat(result.status()).isEqualTo(ApprovalStatus.APPROVED);
        verify(userRoleRepo, never()).save(any(UserRole.class));
    }

    @Test
    void submitRoutesByExplicitSecondaryDepartmentAndBlocksUnassignedDepartment() {
        PermissionApprovalRepository approvalRepo = mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        SodPolicyUseCase sodUseCase = mock(SodPolicyUseCase.class);
        ApprovalWorkflowOutboxPort outboxPort = mock(ApprovalWorkflowOutboxPort.class);
        UserRepository userRepo = mock(UserRepository.class);
        UserDepartmentRepository deptRepo = mock(UserDepartmentRepository.class);

        when(userRoleRepo.findActiveByUser(1L, 10L)).thenReturn(List.of());
        when(sodUseCase.checkRoleConflict(1L, Set.of(200L))).thenReturn(SodConflictCheckResult.pass());
        when(approvalRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(deptRepo.listByUser(1L, 10L, false, now)).thenReturn(List.of(
                new UserDepartmentAssignment(
                        701L, 1L, 10L, 300L, 400L, AssignmentType.PRIMARY, true,
                        null, 0, AssignmentStatus.ACTIVE, now.minusSeconds(10), null, 0L, now, now),
                new UserDepartmentAssignment(
                        702L, 1L, 10L, 301L, 401L, AssignmentType.SECONDARY, false,
                        null, 1, AssignmentStatus.ACTIVE, now.minusSeconds(10), null, 0L, now, now)));

        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, sodUseCase, () -> 9002L, clock,
                null, null, outboxPort, userRepo, deptRepo, null, true);

        // Explicit secondary department routes snapshot to (301, 401)
        useCase.submitRequest(1L, 10L, 301L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Secondary dept need", 48);
        ArgumentCaptor<ApprovalWorkflowOutboxPort.SubmitCommand> captor =
                ArgumentCaptor.forClass(ApprovalWorkflowOutboxPort.SubmitCommand.class);
        verify(outboxPort).appendSubmit(captor.capture(), eq(now));
        assertThat(captor.getValue().applicantDepartmentId()).isEqualTo(301L);
        assertThat(captor.getValue().applicantPositionId()).isEqualTo(401L);

        // Unassigned department fails closed with 403 IAM_APPROVAL_DEPARTMENT_NOT_ASSIGNED
        assertThatThrownBy(() -> useCase.submitRequest(
                1L, 10L, 999L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Spoofed dept", 48))
                .isInstanceOf(UserAssignmentException.class)
                .satisfies(ex -> {
                    UserAssignmentException uae = (UserAssignmentException) ex;
                    assertThat(uae.httpStatus()).isEqualTo(403);
                    assertThat(uae.errorCode()).isEqualTo(UserAssignmentException.CODE_APPROVAL_DEPT_NOT_ASSIGNED);
                });
    }
}
