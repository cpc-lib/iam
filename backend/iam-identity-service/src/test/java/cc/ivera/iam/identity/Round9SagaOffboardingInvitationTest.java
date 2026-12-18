package cc.ivera.iam.identity;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.command.CreateUserCommand;
import cc.ivera.iam.identity.application.command.TenantBootstrapCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantOffboardingRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.TransactionRunner;
import cc.ivera.iam.identity.application.port.out.UserInvitationRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.application.service.CreateUserUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantOffboardingUseCase;
import cc.ivera.iam.identity.application.service.ManageUserInvitationUseCase;
import cc.ivera.iam.identity.application.service.TenantBootstrapUseCase;
import cc.ivera.iam.identity.domain.model.IdentityType;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantOffboardingJob;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserInvitation;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Round 9 tests: DEF-170 ③ (TenantBootstrap 3-phase Saga), DEF-172 ③ (Tenant Offboarding),
 * and DEF-173 ④ (INVITED user invitation & one-time activation lifecycle).
 */
class Round9SagaOffboardingInvitationTest {

    private static final long ROOT_TENANT_ID = 10001L;
    private static final long TARGET_TENANT_ID = 20001L;
    private static final long OPERATOR_ID = 90001L;
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T02:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Test
    void tenantBootstrapSagaRunsRemoteProvisioningOutsideDbTxAndCompensatesToSuspendedOnFailure() {
        TenantRepository tenantRepo = mock(TenantRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        TenantPermissionProvisioningPort authzPort = mock(TenantPermissionProvisioningPort.class);
        LoginProjectionOutboxPort projectionPort = mock(LoginProjectionOutboxPort.class);
        PositiveIdGenerator idGen = new AtomicLong(70000L)::incrementAndGet;

        AtomicBoolean insideTx = new AtomicBoolean(false);
        AtomicInteger txCount = new AtomicInteger(0);
        TransactionRunner trackingTxRunner = new TransactionRunner() {
            @Override
            public <T> T execute(Supplier<T> action) {
                txCount.incrementAndGet();
                insideTx.set(true);
                try {
                    return action.get();
                } finally {
                    insideTx.set(false);
                }
            }
        };

        when(tenantRepo.findByCode("saga_ok")).thenReturn(Optional.empty());
        doAnswer(inv -> {
            assertThat(insideTx.get()).as("remote initUserPassword must run OUTSIDE DB transaction").isFalse();
            return null;
        }).when(userRepo).initUserPassword(anyLong(), anyLong(), eq("InitPass123!"));
        doAnswer(inv -> {
            assertThat(insideTx.get()).as("remote provisionAdminPermissions must run OUTSIDE DB transaction").isFalse();
            return null;
        }).when(authzPort).provisionAdminPermissions(anyLong(), anyLong());

        TenantBootstrapUseCase useCase = new TenantBootstrapUseCase(
                tenantRepo, userRepo, roleRepo, userRoleRepo, null, authzPort,
                idGen, FIXED_CLOCK, projectionPort, trackingTxRunner);

        var okResult = useCase.bootstrap(new TenantBootstrapCommand(
                "saga_ok", "Saga OK", IdentityType.USERNAME, "admin_ok", "Admin", "InitPass123!", "req-1"));
        assertThat(okResult.status()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(txCount.get()).isEqualTo(2); // Phase 1 TX + Phase 3 TX

        // Remote failure in Phase 2 compensates by marking tenant SUSPENDED (never ACTIVE!)
        when(tenantRepo.findByCode("saga_fail")).thenReturn(Optional.empty());
        doThrow(new IllegalStateException("authz service unavailable"))
                .when(authzPort).provisionAdminPermissions(anyLong(), anyLong());

        assertThatThrownBy(() -> useCase.bootstrap(new TenantBootstrapCommand(
                "saga_fail", "Saga Fail", IdentityType.USERNAME, "admin_fail", "Admin", "InitPass123!", "req-2")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("authz service unavailable");

        verify(tenantRepo).updateStatus(anyLong(), eq(TenantStatus.SUSPENDED), eq(0L));
    }

    @Test
    void tenantOffboardingEnforcesRootProtectionCoolingPeriodConfirmCodeAndErasure() {
        TenantOffboardingRepository offboardRepo = mock(TenantOffboardingRepository.class);
        TenantRepository tenantRepo = mock(TenantRepository.class);
        TenantGovernanceConfigRepository configRepo = mock(TenantGovernanceConfigRepository.class);
        UserSessionRevocationPort sessionPort = mock(UserSessionRevocationPort.class);
        LoginProjectionOutboxPort projectionPort = mock(LoginProjectionOutboxPort.class);
        AuditEventRecorder auditRecorder = mock(AuditEventRecorder.class);
        PositiveIdGenerator idGen = new AtomicLong(80000L)::incrementAndGet;

        ManageTenantOffboardingUseCase useCase = new ManageTenantOffboardingUseCase(
                offboardRepo, tenantRepo, configRepo, sessionPort, projectionPort,
                idGen, ROOT_TENANT_ID, FIXED_CLOCK, auditRecorder);

        // 1. Root tenant protected
        assertThatThrownBy(() -> useCase.initiate(new ManageTenantOffboardingUseCase.InitiateOffboardingCommand(
                ROOT_TENANT_ID, OPERATOR_ID, ROOT_TENANT_ID, 14, "attempt")))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> assertThat(((PlatformGovernanceException) ex).errorCode())
                        .isEqualTo("IAM_ROOT_TENANT_PROTECTED"));

        // 2. Initiate offboarding disables tenant, revokes sessions, snapshots compliance counts
        Tenant acme = new Tenant(TARGET_TENANT_ID, "acme", "Acme Corp", TenantStatus.ACTIVE, 1L, FIXED_NOW, FIXED_NOW);
        when(tenantRepo.findById(TARGET_TENANT_ID)).thenReturn(Optional.of(acme));
        when(offboardRepo.findLatestByTenantId(TARGET_TENANT_ID)).thenReturn(Optional.empty());
        when(configRepo.countActiveUsers(TARGET_TENANT_ID)).thenReturn(12L);
        when(configRepo.countActiveRoles(TARGET_TENANT_ID)).thenReturn(4L);

        TenantOffboardingJob created = useCase.initiate(new ManageTenantOffboardingUseCase.InitiateOffboardingCommand(
                ROOT_TENANT_ID, OPERATOR_ID, TARGET_TENANT_ID, 14, "Contract terminated"));
        assertThat(created.status()).isEqualTo(TenantOffboardingJob.STATUS_COOLING_DOWN);
        assertThat(created.exportSnapshotJson()).contains("\"activeUsers\":12").contains("\"activeRoles\":4");
        verify(tenantRepo).updateStatus(TARGET_TENANT_ID, TenantStatus.DISABLED, 1L);
        verify(sessionPort).revokeTenantSessions(TARGET_TENANT_ID);

        // 3. Finalize before cooling ends fails with 409 IAM_OFFBOARDING_COOLING_ACTIVE
        when(offboardRepo.findLatestByTenantId(TARGET_TENANT_ID)).thenReturn(Optional.of(created));
        assertThatThrownBy(() -> useCase.finalizeErasure(new ManageTenantOffboardingUseCase.FinalizeErasureCommand(
                ROOT_TENANT_ID, OPERATOR_ID, TARGET_TENANT_ID, "acme", "too early")))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> assertThat(((PlatformGovernanceException) ex).errorCode())
                        .isEqualTo("IAM_OFFBOARDING_COOLING_ACTIVE"));

        // 4. Finalize after cooling elapsed: wrong confirm code fails, right code erases
        TenantOffboardingJob elapsedJob = new TenantOffboardingJob(
                created.id(), TARGET_TENANT_ID, TenantOffboardingJob.STATUS_COOLING_DOWN, created.reason(),
                0, FIXED_NOW.minus(1, ChronoUnit.HOURS), created.exportSnapshotJson(),
                OPERATOR_ID, null, 0L, FIXED_NOW.minus(2, ChronoUnit.HOURS), FIXED_NOW.minus(2, ChronoUnit.HOURS));
        when(offboardRepo.findLatestByTenantId(TARGET_TENANT_ID)).thenReturn(Optional.of(elapsedJob));

        assertThatThrownBy(() -> useCase.finalizeErasure(new ManageTenantOffboardingUseCase.FinalizeErasureCommand(
                ROOT_TENANT_ID, OPERATOR_ID, TARGET_TENANT_ID, "wrong_code", "erase")))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> assertThat(((PlatformGovernanceException) ex).errorCode())
                        .isEqualTo("IAM_OFFBOARDING_CONFIRM_MISMATCH"));

        when(offboardRepo.markErased(elapsedJob.id(), TARGET_TENANT_ID, OPERATOR_ID, 0L, FIXED_NOW)).thenReturn(true);
        TenantOffboardingJob erased = useCase.finalizeErasure(new ManageTenantOffboardingUseCase.FinalizeErasureCommand(
                ROOT_TENANT_ID, OPERATOR_ID, TARGET_TENANT_ID, "acme", "GDPR erasure"));
        assertThat(erased.status()).isEqualTo(TenantOffboardingJob.STATUS_ERASED);
        verify(offboardRepo).softDeleteTenant(TARGET_TENANT_ID, FIXED_NOW);
    }

    @Test
    void invitedUserCreationAndOneTimeHashedActivationLifecycleWorksEndToEnd() {
        UserRepository userRepo = mock(UserRepository.class);
        TenantRepository tenantRepo = mock(TenantRepository.class);
        LoginProjectionOutboxPort projectionPort = mock(LoginProjectionOutboxPort.class);
        AuditEventRecorder auditRecorder = mock(AuditEventRecorder.class);
        UserInvitationRepository invitationRepo = mock(UserInvitationRepository.class);
        PositiveIdGenerator idGen = new AtomicLong(90000L)::incrementAndGet;

        Tenant acme = new Tenant(TARGET_TENANT_ID, "acme", "Acme", TenantStatus.ACTIVE, 1L, FIXED_NOW, FIXED_NOW);
        when(tenantRepo.findById(TARGET_TENANT_ID)).thenReturn(Optional.of(acme));
        when(tenantRepo.findByCode("acme")).thenReturn(Optional.of(acme));

        // 1. Blank initialPassword creates UserStatus.INVITED without calling initUserPassword
        CreateUserUseCase createUserUseCase = new CreateUserUseCase(
                userRepo, tenantRepo, idGen, FIXED_CLOCK, auditRecorder, projectionPort);
        var created = createUserUseCase.create(new CreateUserCommand(
                TARGET_TENANT_ID, "Invited User", IdentityType.USERNAME, "invited_01",
                null, null, null, null, "invited@acme.com", null, "t-inv", OPERATOR_ID));
        assertThat(created.status()).isEqualTo(UserStatus.INVITED);
        verify(userRepo, never()).initUserPassword(anyLong(), anyLong(), any());

        // 2. Issue one-time invitation stores SHA-256 hash only
        User invitedUser = new User(created.userId(), TARGET_TENANT_ID, "invited_01", "Invited User",
                "invited@acme.com", null, null, null, UserStatus.INVITED, 0L, FIXED_NOW, FIXED_NOW);
        when(userRepo.findById(TARGET_TENANT_ID, created.userId())).thenReturn(Optional.of(invitedUser));
        when(userRepo.findIdentitiesByUser(TARGET_TENANT_ID, created.userId())).thenReturn(List.of());

        ManageUserInvitationUseCase invitationUseCase = new ManageUserInvitationUseCase(
                invitationRepo, userRepo, tenantRepo, projectionPort, idGen, FIXED_CLOCK, auditRecorder);
        var issued = invitationUseCase.issue(TARGET_TENANT_ID, created.userId(), OPERATOR_ID, 48);

        ArgumentCaptor<UserInvitation> invCaptor = ArgumentCaptor.forClass(UserInvitation.class);
        verify(invitationRepo).insert(invCaptor.capture());
        UserInvitation stored = invCaptor.getValue();
        assertThat(stored.tokenHash()).isEqualTo(ManageUserInvitationUseCase.sha256Hex(issued.activationToken()));
        assertThat(stored.tokenHash()).isNotEqualTo(issued.activationToken());

        // 3. Activate with valid token initializes password, activates user, marks token ACCEPTED
        when(invitationRepo.findByTokenHash(TARGET_TENANT_ID, stored.tokenHash())).thenReturn(Optional.of(stored));
        when(invitationRepo.markAccepted(TARGET_TENANT_ID, stored.id(), 0L, FIXED_NOW)).thenReturn(true);

        var activated = invitationUseCase.activate("acme", issued.activationToken(), "MyStrongPass123!");
        assertThat(activated.status()).isEqualTo("ACTIVE");
        verify(userRepo).initUserPassword(TARGET_TENANT_ID, created.userId(), "MyStrongPass123!");
        verify(userRepo).updateStatus(TARGET_TENANT_ID, created.userId(), UserStatus.ACTIVE, 0L);

        // 4. Expired token returns 410 IAM_INVITATION_EXPIRED
        UserInvitation expired = new UserInvitation(
                999L, TARGET_TENANT_ID, created.userId(), ManageUserInvitationUseCase.sha256Hex("expired-tok"),
                UserInvitation.STATUS_PENDING, FIXED_NOW.minus(1, ChronoUnit.MINUTES),
                null, OPERATOR_ID, 0L, FIXED_NOW.minus(2, ChronoUnit.HOURS), FIXED_NOW.minus(2, ChronoUnit.HOURS));
        when(invitationRepo.findByTokenHash(TARGET_TENANT_ID, expired.tokenHash())).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> invitationUseCase.activate("acme", "expired-tok", "MyStrongPass123!"))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> {
                    PlatformGovernanceException pge = (PlatformGovernanceException) ex;
                    assertThat(pge.httpStatus()).isEqualTo(410);
                    assertThat(pge.errorCode()).isEqualTo("IAM_INVITATION_EXPIRED");
                });
    }
}
