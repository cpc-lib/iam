package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.command.CreateUserCommand;
import cc.ivera.iam.identity.application.port.out.ApprovalWorkflowOutboxPort;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.PermissionApprovalRepository;
import cc.ivera.iam.identity.application.port.out.SodPolicyRepository;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UiSchemaRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.IdentityType;
import cc.ivera.iam.identity.domain.model.SodConflictCheckResult;
import cc.ivera.iam.identity.domain.model.SodPolicy;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserStatus;
import cc.ivera.iam.identity.domain.model.navigation.FieldSchema;
import cc.ivera.iam.identity.domain.model.navigation.PageSchema;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Core business unit tests for {@code iam-identity-service} use cases:
 * User creation, Tenant disabling + session revocation, Password reset isolation,
 * SoD conflict evaluation, DB-driven UI schema overrides, and Approval distributed compensation
 * (DEF-004, DEF-006, DEF-010, DEF-012).
 */
class IdentityCoreUseCasesTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-10T06:00:00Z"), ZoneOffset.UTC);

    @Test
    void createUserRejectsDisabledTenantAndPersistsActiveTenantUser() {
        UserRepository userRepo = Mockito.mock(UserRepository.class);
        TenantRepository tenantRepo = Mockito.mock(TenantRepository.class);
        AuditEventRecorder auditEventRecorder = Mockito.mock(AuditEventRecorder.class);
        LoginProjectionOutboxPort loginProjectionOutboxPort = Mockito.mock(LoginProjectionOutboxPort.class);
        AtomicLong seq = new AtomicLong(1000L);
        CreateUserUseCase useCase = new CreateUserUseCase(
                userRepo, tenantRepo, seq::incrementAndGet, FIXED_CLOCK,
                auditEventRecorder, loginProjectionOutboxPort);

        when(tenantRepo.findById(2001L)).thenReturn(Optional.of(
                new Tenant(2001L, "disabled_co", "Disabled Co", TenantStatus.DISABLED, 1L, FIXED_CLOCK.instant(), FIXED_CLOCK.instant())));
        assertThatThrownBy(() -> useCase.create(new CreateUserCommand(
                2001L, "Alice", IdentityType.USERNAME, "alice", "Init@12345", "req-1")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not active");

        when(tenantRepo.findById(2002L)).thenReturn(Optional.of(
                new Tenant(2002L, "acme", "Acme", TenantStatus.ACTIVE, 1L, FIXED_CLOCK.instant(), FIXED_CLOCK.instant())));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var result = useCase.create(new CreateUserCommand(
                2002L, "Bob", IdentityType.USERNAME, "bob", "Init@12345",
                10L, 20L, "bob@acme.com", "13800138000", "req-2", 555L));

        assertThat(result.userId()).isGreaterThan(1000L);
        verify(userRepo).save(any(User.class));
        verify(userRepo).saveUserIdentity(anyLong(), eq(2002L), eq(result.userId()), eq("USERNAME"), eq("bob"), any(), eq("ACTIVE"));
        verify(userRepo).saveUserIdentity(anyLong(), eq(2002L), eq(result.userId()), eq("EMAIL"), eq("bob@acme.com"), any(), eq("ACTIVE"));
        verify(auditEventRecorder).record(new AuditEvent(
                2002L,
                555L,
                "CREATE",
                "USER",
                result.userId(),
                null,
                null,
                null));
        ArgumentCaptor<IdentityProjectionCommand> projectionCaptor =
                ArgumentCaptor.forClass(IdentityProjectionCommand.class);
        verify(loginProjectionOutboxPort, times(3))
                .appendIdentityChanged(projectionCaptor.capture(), eq(FIXED_CLOCK.instant()));
        assertThat(projectionCaptor.getAllValues())
                .extracting(IdentityProjectionCommand::identityType)
                .containsExactly("USERNAME", "EMAIL", "PHONE");
        assertThat(projectionCaptor.getAllValues()).allSatisfy(change -> {
            assertThat(change.tenantId()).isEqualTo(2002L);
            assertThat(change.userId()).isEqualTo(result.userId());
            assertThat(change.tenantCode()).isEqualTo("acme");
            assertThat(change.userStatus()).isEqualTo("ACTIVE");
            assertThat(change.tenantStatus()).isEqualTo("ACTIVE");
            assertThat(change.identityStatus()).isEqualTo("ACTIVE");
            assertThat(change.deleted()).isFalse();
        });
    }

    @Test
    void disableTenantProtectsRootTenantAndRevokesSessionsViaPort() {
        TenantRepository tenantRepo = Mockito.mock(TenantRepository.class);
        UserSessionRevocationPort revocationPort = Mockito.mock(UserSessionRevocationPort.class);
        AuditEventRecorder auditEventRecorder = Mockito.mock(AuditEventRecorder.class);
        LoginProjectionOutboxPort loginProjectionOutboxPort = Mockito.mock(LoginProjectionOutboxPort.class);
        DisableTenantUseCase useCase = new DisableTenantUseCase(
                tenantRepo, revocationPort, 10001L, auditEventRecorder,
                loginProjectionOutboxPort, FIXED_CLOCK);

        assertThatThrownBy(() -> useCase.disableTenant(10001L))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("核心根租户");

        when(tenantRepo.findById(2002L)).thenReturn(Optional.of(
                new Tenant(2002L, "acme", "Acme", TenantStatus.ACTIVE, 3L, FIXED_CLOCK.instant(), FIXED_CLOCK.instant())));
        when(tenantRepo.isSessionRevocationPending(2002L)).thenReturn(true);
        useCase.disableTenant(2002L, 555L);

        verify(tenantRepo).updateStatus(2002L, TenantStatus.DISABLED, 3L);
        verify(revocationPort).revokeTenantSessions(2002L);
        verify(tenantRepo).markSessionRevocationCompleted(2002L);
        verify(auditEventRecorder).record(new AuditEvent(
                2002L,
                555L,
                "DISABLE",
                "TENANT",
                2002L,
                null,
                null,
                null));
        verify(loginProjectionOutboxPort).appendTenantChanged(
                new TenantProjectionCommand(2002L, "acme", "DISABLED"), FIXED_CLOCK.instant());
    }

    @Test
    void disableTenantRetriesRevocationThatFailedWhileAlreadyDisabled() {
        TenantRepository tenantRepo = Mockito.mock(TenantRepository.class);
        UserSessionRevocationPort revocationPort = Mockito.mock(UserSessionRevocationPort.class);
        DisableTenantUseCase useCase = new DisableTenantUseCase(
                tenantRepo, revocationPort, 10001L, Mockito.mock(AuditEventRecorder.class),
                Mockito.mock(LoginProjectionOutboxPort.class), FIXED_CLOCK);

        when(tenantRepo.findById(2002L)).thenReturn(Optional.of(new Tenant(
                2002L, "acme", "Acme", TenantStatus.DISABLED, 4L,
                FIXED_CLOCK.instant(), FIXED_CLOCK.instant())));
        // The revocation intent survived the previous failure (DEF-155).
        when(tenantRepo.isSessionRevocationPending(2002L)).thenReturn(true);
        doThrow(new IllegalStateException("auth service unavailable"))
                .doNothing()
                .when(revocationPort).revokeTenantSessions(2002L);

        assertThatThrownBy(() -> useCase.disableTenant(2002L))
                .isInstanceOf(IllegalStateException.class);
        verify(tenantRepo, never()).markSessionRevocationCompleted(2002L);

        // Repeating the operation must retry instead of short-circuiting on "already disabled".
        useCase.disableTenant(2002L);

        verify(revocationPort, times(2)).revokeTenantSessions(2002L);
        verify(tenantRepo).markSessionRevocationCompleted(2002L);
        verify(tenantRepo, never()).updateStatus(eq(2002L), eq(TenantStatus.DISABLED), any());
    }

    @Test
    void disableTenantSkipsRevocationWhenAlreadyCompleted() {
        TenantRepository tenantRepo = Mockito.mock(TenantRepository.class);
        UserSessionRevocationPort revocationPort = Mockito.mock(UserSessionRevocationPort.class);
        DisableTenantUseCase useCase = new DisableTenantUseCase(
                tenantRepo, revocationPort, 10001L, Mockito.mock(AuditEventRecorder.class),
                Mockito.mock(LoginProjectionOutboxPort.class), FIXED_CLOCK);

        when(tenantRepo.findById(2002L)).thenReturn(Optional.of(new Tenant(
                2002L, "acme", "Acme", TenantStatus.DISABLED, 4L,
                FIXED_CLOCK.instant(), FIXED_CLOCK.instant())));
        when(tenantRepo.isSessionRevocationPending(2002L)).thenReturn(false);

        useCase.disableTenant(2002L);

        verifyNoInteractions(revocationPort);
        verify(tenantRepo, never()).markSessionRevocationCompleted(2002L);
    }

    @Test
    void enableTenantWritesStatusAndRecordsAuditOnlyWhenOperatorPresent() {
        TenantRepository tenantRepo = Mockito.mock(TenantRepository.class);
        AuditEventRecorder auditEventRecorder = Mockito.mock(AuditEventRecorder.class);
        LoginProjectionOutboxPort loginProjectionOutboxPort = Mockito.mock(LoginProjectionOutboxPort.class);
        EnableTenantUseCase useCase = new EnableTenantUseCase(
                tenantRepo, auditEventRecorder, loginProjectionOutboxPort, FIXED_CLOCK);

        when(tenantRepo.findById(2002L)).thenReturn(Optional.of(
                new Tenant(2002L, "acme", "Acme", TenantStatus.DISABLED, 4L,
                        FIXED_CLOCK.instant(), FIXED_CLOCK.instant())));

        useCase.enableTenant(2002L, 555L);

        verify(tenantRepo).updateStatus(2002L, TenantStatus.ACTIVE, 4L);
        verify(auditEventRecorder).record(new AuditEvent(
                2002L,
                555L,
                "ENABLE",
                "TENANT",
                2002L,
                null,
                null,
                null));

        // Operator-less system paths still enable but never fabricate an audit fact.
        useCase.enableTenant(2002L);

        verify(tenantRepo, times(2)).updateStatus(2002L, TenantStatus.ACTIVE, 4L);
        verify(auditEventRecorder, times(1)).record(any(AuditEvent.class));
        verify(loginProjectionOutboxPort, times(2)).appendTenantChanged(
                new TenantProjectionCommand(2002L, "acme", "ACTIVE"), FIXED_CLOCK.instant());
    }

    @Test
    void retryPendingRevocationsContinuesAfterSingleTenantFailure() {
        TenantRepository tenantRepo = Mockito.mock(TenantRepository.class);
        UserSessionRevocationPort revocationPort = Mockito.mock(UserSessionRevocationPort.class);
        RetryPendingTenantSessionRevocationsUseCase useCase =
                new RetryPendingTenantSessionRevocationsUseCase(tenantRepo, revocationPort);

        when(tenantRepo.findPendingSessionRevocationTenantIds(50)).thenReturn(List.of(2002L, 2003L));
        doThrow(new IllegalStateException("auth service unavailable"))
                .when(revocationPort).revokeTenantSessions(2002L);

        int revoked = useCase.retryPending(50);

        assertThat(revoked).isOne();
        verify(revocationPort).revokeTenantSessions(2003L);
        verify(tenantRepo).markSessionRevocationCompleted(2003L);
        verify(tenantRepo, never()).markSessionRevocationCompleted(2002L);
    }

    @Test
    void resetPasswordBlocksCrossTenantAndRevokesSessionsOnSuccess() {
        UserRepository userRepo = Mockito.mock(UserRepository.class);
        UserSessionRevocationPort revocationPort = Mockito.mock(UserSessionRevocationPort.class);
        ResetUserPasswordUseCase useCase = new ResetUserPasswordUseCase(userRepo, revocationPort);

        User bob = new User(501L, 2002L, "bob", "Bob", "bob@acme.com", null, 10L, 20L,
                UserStatus.ACTIVE, 1L, FIXED_CLOCK.instant(), FIXED_CLOCK.instant());
        when(userRepo.findById(2002L, 501L)).thenReturn(Optional.of(bob));
        when(userRepo.isTenantAdmin(2002L, 501L)).thenReturn(false);

        assertThatThrownBy(() -> useCase.resetPassword(9999L, 2002L, 501L, "NewPass@2026", "test"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("跨租户");

        var res = useCase.resetPassword(2002L, 2002L, 501L, "NewPass@2026", "admin reset");
        assertThat(res.userId()).isEqualTo(501L);
        assertThat(res.isTemporary()).isFalse();
        verify(userRepo).resetPassword(eq(2002L), eq(501L), anyString(), eq(true));
        verify(revocationPort).kickUserSessions(2002L, 501L);
    }

    @Test
    void sodPolicyDetectsMutuallyExclusiveRoleConflicts() {
        SodPolicyRepository sodRepo = Mockito.mock(SodPolicyRepository.class);
        SodPolicyUseCase useCase = new SodPolicyUseCase(sodRepo, () -> 801L, FIXED_CLOCK);

        SodPolicy policy = new SodPolicy(
                801L, 2002L, "FIN_SOD", "财务制单与复核互斥", "禁止同时持有",
                List.of(101L, 102L), 1, "STATIC", "CRITICAL", "ACTIVE", 1L,
                FIXED_CLOCK.instant(), FIXED_CLOCK.instant());
        when(sodRepo.findByTenant(2002L)).thenReturn(List.of(policy));

        SodConflictCheckResult conflict = useCase.checkRoleConflict(2002L, List.of(101L, 102L));
        assertThat(conflict.violated()).isTrue();
        assertThat(conflict.conflictingRoleIds()).containsExactlyInAnyOrder(101L, 102L);

        SodConflictCheckResult safe = useCase.checkRoleConflict(2002L, List.of(101L, 999L));
        assertThat(safe.violated()).isFalse();
    }

    @Test
    void uiSchemaUseCasesPreferDatabaseOverridesAndFallbackToBuiltInCatalog() {
        UiSchemaRepository uiRepo = Mockito.mock(UiSchemaRepository.class);
        PageSchema dbPage = new PageSchema("identity-users", "自定义用户管理", "USER", List.of(), List.of());
        FieldSchema dbField = new FieldSchema("USER", List.of());

        when(uiRepo.findPageSchema("identity-users")).thenReturn(Optional.of(dbPage));
        when(uiRepo.findPageSchema("identity-roles")).thenReturn(Optional.empty());
        when(uiRepo.findFieldSchema("USER")).thenReturn(Optional.of(dbField));
        when(uiRepo.findFieldSchema("ROLE")).thenReturn(Optional.empty());

        GetPageSchemaUseCase pageUseCase = new GetPageSchemaUseCase(uiRepo);
        GetFieldSchemaUseCase fieldUseCase = new GetFieldSchemaUseCase(uiRepo);

        assertThat(pageUseCase.getPageSchema("identity-users")).contains(dbPage);
        assertThat(pageUseCase.getPageSchema("identity-roles"))
                .isPresent()
                .get()
                .extracting(PageSchema::title)
                .isEqualTo("角色管理");

        assertThat(fieldUseCase.getFieldSchema("USER")).contains(dbField);
        assertThat(fieldUseCase.getFieldSchema("ROLE")).isPresent();
    }

    @Test
    void submitApprovalRequestAppendsOutboxEventAndFailsClosedOnPersistenceError() {
        PermissionApprovalRepository approvalRepo = Mockito.mock(PermissionApprovalRepository.class);
        UserRoleRepository userRoleRepo = Mockito.mock(UserRoleRepository.class);
        ApprovalWorkflowOutboxPort outboxPort = Mockito.mock(ApprovalWorkflowOutboxPort.class);

        when(approvalRepo.save(any())).thenThrow(new IllegalStateException("DB write timeout"));

        PermissionApprovalUseCase useCase = new PermissionApprovalUseCase(
                approvalRepo, userRoleRepo, null, () -> 70001L, FIXED_CLOCK,
                null, null, outboxPort, null, true);

        assertThatThrownBy(() -> useCase.submitRequest(
                2002L, 501L, ApprovalRequestType.ROLE_ASSIGN, 101L, "Auditor", "Need audit role", 48))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB write timeout");

        // 提交链路只追加本地 Outbox 事件（与审批单同事务）；持久化失败由事务回滚兜底，
        // 不再存在"先同步建流程、再补偿取消"的远程副作用（SPEC §5.4）。
        verify(outboxPort).appendSubmit(any(), eq(FIXED_CLOCK.instant()));
    }
}
