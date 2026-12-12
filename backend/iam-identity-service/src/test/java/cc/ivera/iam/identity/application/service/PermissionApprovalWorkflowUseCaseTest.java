package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowClientPort;
import cc.ivera.iam.identity.application.port.out.PermissionApprovalRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.ApprovalStatus;
import cc.ivera.iam.identity.domain.model.PermissionApprovalRequest;
import cc.ivera.iam.identity.domain.model.SodConflictCheckResult;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserRole;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.junit.jupiter.api.Test;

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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PermissionApprovalWorkflowUseCaseTest {

    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    @Test
    void strictModeBlocksSubmitWhenNoWorkflowConfigured() {
        PermissionApprovalRepository approvalRepo = mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        SodPolicyUseCase sodUseCase = mock(SodPolicyUseCase.class);
        ApprovalWorkflowClientPort workflowClient = mock(ApprovalWorkflowClientPort.class);
        UserRepository userRepo = mock(UserRepository.class);

        when(userRoleRepo.findActiveByUser(1L, 10L)).thenReturn(List.of());
        when(sodUseCase.checkRoleConflict(1L, Set.of(200L))).thenReturn(SodConflictCheckResult.pass());
        when(userRepo.findById(1L, 10L)).thenReturn(Optional.of(
                new User(10L, 1L, "alice", "Alice", null, null, 300L, 400L, UserStatus.ACTIVE, 0, now, now)));
        when(workflowClient.startWorkflow(any())).thenThrow(
                new IllegalStateException("IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED: no active workflow"));

        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, sodUseCase, () -> 9001L, clock,
                null, null, workflowClient, userRepo, true);

        assertThatThrownBy(() -> useCase.submitRequest(1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Need ops", 24))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED");
        verify(approvalRepo, never()).save(any());
    }

    @Test
    void submitStartsWorkflowAndStoresInProgressWithProcessInstanceId() {
        PermissionApprovalRepository approvalRepo = mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        SodPolicyUseCase sodUseCase = mock(SodPolicyUseCase.class);
        ApprovalWorkflowClientPort workflowClient = mock(ApprovalWorkflowClientPort.class);
        UserRepository userRepo = mock(UserRepository.class);

        when(userRoleRepo.findActiveByUser(1L, 10L)).thenReturn(List.of());
        when(sodUseCase.checkRoleConflict(1L, Set.of(200L))).thenReturn(SodConflictCheckResult.pass());
        when(userRepo.findById(1L, 10L)).thenReturn(Optional.of(
                new User(10L, 1L, "alice", "Alice", null, null, 300L, 400L, UserStatus.ACTIVE, 0, now, now)));
        when(workflowClient.startWorkflow(any())).thenReturn(
                new ApprovalWorkflowClientPort.WorkflowStartResult("proc-1001", "role_assign_flow", 2));
        when(approvalRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, sodUseCase, () -> 9001L, clock,
                null, null, workflowClient, userRepo, true);

        PermissionApprovalRequest created = useCase.submitRequest(
                1L, 10L, ApprovalRequestType.ROLE_ASSIGN, 200L, "OPS", "Need ops", 48);

        assertThat(created.status()).isEqualTo(ApprovalStatus.IN_PROGRESS);
        assertThat(created.processInstanceId()).isEqualTo("proc-1001");
        assertThat(created.workflowKey()).isEqualTo("role_assign_flow");
        assertThat(created.workflowVersion()).isEqualTo(2);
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
}
