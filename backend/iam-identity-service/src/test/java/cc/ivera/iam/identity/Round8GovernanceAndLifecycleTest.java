package cc.ivera.iam.identity;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.command.CreateRoleCommand;
import cc.ivera.iam.identity.application.command.CreateUserCommand;
import cc.ivera.iam.identity.application.command.DisableUserCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.PlatformMenuRepository;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.application.port.out.TenantPackageRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.application.service.AssignTenantMenusUseCase;
import cc.ivera.iam.identity.application.service.BatchImportUsersUseCase;
import cc.ivera.iam.identity.application.service.CreateRoleUseCase;
import cc.ivera.iam.identity.application.service.CreateUserUseCase;
import cc.ivera.iam.identity.application.service.DisableUserUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantGovernanceConfigUseCase;
import cc.ivera.iam.identity.application.service.SyncTenantPackageUseCase;
import cc.ivera.iam.identity.domain.model.EntitlementMode;
import cc.ivera.iam.identity.domain.model.IdentityType;
import cc.ivera.iam.identity.domain.model.MenuScope;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantMenuEntitlement;
import cc.ivera.iam.identity.domain.model.TenantPackage;
import cc.ivera.iam.identity.domain.model.TenantQuota;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Round 8 tests: SPEC 48 Phase 2 (package batch sync & cross-service API permission pruning),
 * DEF-172 (tenant policy & hard quotas), DEF-173 ③ (JML offboarding cleanup), DEF-182 ① (batch user import).
 */
class Round8GovernanceAndLifecycleTest {

    private static final long ROOT_TENANT_ID = 10001L;
    private static final long TENANT_A = 20001L;
    private static final long TENANT_B = 20002L;
    private static final long OPERATOR_ID = 90001L;
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T01:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    private static PlatformMenu menu(long id, Long parentId, String key, String permCode, String permJson) {
        return new PlatformMenu(
                id, parentId, key, parentId == null ? "DIR" : "MENU",
                MenuScope.TENANT_ASSIGNABLE, key, "/" + key, null, "Icon",
                10, permCode, permJson, "ACTIVE", true, 1L, FIXED_NOW, FIXED_NOW);
    }

    @Test
    void assignTenantMenusPrunesRevokedApiPermissionsViaAuthzPortAndPackageSyncSupportsDryRunAndExecute() {
        TenantMenuEntitlementRepository entitlementRepo = mock(TenantMenuEntitlementRepository.class);
        PlatformMenuRepository catalogRepo = mock(PlatformMenuRepository.class);
        TenantPackageRepository packageRepo = mock(TenantPackageRepository.class);
        AuditEventRecorder auditRecorder = mock(AuditEventRecorder.class);
        TenantPermissionProvisioningPort authzPort = mock(TenantPermissionProvisioningPort.class);
        AtomicLong seq = new AtomicLong(60000L);
        PositiveIdGenerator idGen = seq::incrementAndGet;

        PlatformMenu mUsers = menu(101L, null, "users", "user:read", "[\"user:create\"]");
        PlatformMenu mAudit = menu(102L, null, "audit", "audit:read", "[\"audit:verify\",\"user:read\"]");
        when(catalogRepo.findAll(null, null)).thenReturn(List.of(mUsers, mAudit));

        TenantPackage stdPkg = new TenantPackage(
                7001L, "STANDARD", "标准版", null, 50, 10_737_418_240L, "ACTIVE", 2L, FIXED_NOW, FIXED_NOW);
        when(packageRepo.findById(7001L)).thenReturn(Optional.of(stdPkg));
        when(packageRepo.findMenuIdsByPackageId(7001L)).thenReturn(List.of(101L));
        when(packageRepo.findBoundActiveTenantIds(7001L)).thenReturn(List.of(TENANT_A, TENANT_B));

        // Tenant A still has mAudit (needs revocation); Tenant B already matches package
        when(entitlementRepo.findTenantMeta(TENANT_A)).thenReturn(Optional.of(
                new TenantMenuEntitlementRepository.TenantEntitlementMeta(
                        TENANT_A, "acme", "Acme", "ACTIVE", 7001L, EntitlementMode.PACKAGE, 1L)));
        when(entitlementRepo.findTenantMeta(TENANT_B)).thenReturn(Optional.of(
                new TenantMenuEntitlementRepository.TenantEntitlementMeta(
                        TENANT_B, "beta", "Beta", "ACTIVE", 7001L, EntitlementMode.PACKAGE, 2L)));
        when(entitlementRepo.findByTenantId(TENANT_A)).thenReturn(List.of(
                new TenantMenuEntitlement(1L, TENANT_A, 101L, "users", "PACKAGE", OPERATOR_ID, FIXED_NOW, 1L),
                new TenantMenuEntitlement(2L, TENANT_A, 102L, "audit", "PACKAGE", OPERATOR_ID, FIXED_NOW, 1L)));
        when(entitlementRepo.findByTenantId(TENANT_B)).thenReturn(List.of(
                new TenantMenuEntitlement(3L, TENANT_B, 101L, "users", "PACKAGE", OPERATOR_ID, FIXED_NOW, 2L)));

        AssignTenantMenusUseCase assignUseCase = new AssignTenantMenusUseCase(
                entitlementRepo, catalogRepo, packageRepo, idGen, FIXED_CLOCK, ROOT_TENANT_ID, auditRecorder, authzPort);
        SyncTenantPackageUseCase syncUseCase = new SyncTenantPackageUseCase(
                packageRepo, catalogRepo, entitlementRepo, assignUseCase, ROOT_TENANT_ID, FIXED_CLOCK, auditRecorder);

        // 1. Dry-run preview mutates nothing
        var preview = syncUseCase.sync(new SyncTenantPackageUseCase.SyncPackageCommand(
                ROOT_TENANT_ID, OPERATOR_ID, 7001L, true, true, "preview"));
        assertThat(preview.dryRun()).isTrue();
        assertThat(preview.boundTenantCount()).isEqualTo(2);
        assertThat(preview.affectedTenantCount()).isEqualTo(1);
        assertThat(preview.unchangedTenantCount()).isEqualTo(1);
        assertThat(preview.totalRemovedCount()).isEqualTo(1);
        verify(entitlementRepo, never()).applyTenantEntitlements(eq(TENANT_A), anyList(), anyList(), eq(true));
        verify(authzPort, never()).pruneRevokedPermissions(eq(TENANT_A), anyList(), any());

        // 2. Real execution syncs Tenant A and prunes ONLY audit:read + audit:verify (NOT user:read still kept by mUsers!)
        when(entitlementRepo.applyTenantEntitlements(eq(TENANT_A), anyList(), anyList(), eq(true)))
                .thenReturn(new TenantMenuEntitlementRepository.SyncResult(1, 2, true));
        when(entitlementRepo.updateTenantEntitlementMeta(TENANT_A, 7001L, EntitlementMode.PACKAGE, 1L))
                .thenReturn(true);
        when(authzPort.pruneRevokedPermissions(eq(TENANT_A), eq(List.of("audit:read", "audit:verify")), any()))
                .thenReturn(3);

        var executed = syncUseCase.sync(new SyncTenantPackageUseCase.SyncPackageCommand(
                ROOT_TENANT_ID, OPERATOR_ID, 7001L, false, true, "降配清理审计模块"));
        assertThat(executed.syncedTenantCount()).isEqualTo(1);
        assertThat(executed.unchangedTenantCount()).isEqualTo(1);
        assertThat(executed.totalPrunedRoleMenuCount()).isEqualTo(2);
        assertThat(executed.totalPrunedApiPermissionCount()).isEqualTo(3);
        verify(authzPort).pruneRevokedPermissions(eq(TENANT_A), eq(List.of("audit:read", "audit:verify")), any());
    }

    @Test
    void tenantHardQuotasEnforceMaxUsersAndMaxRolesAndGovernanceConfigPersistsPolicyAndQuota() {
        TenantGovernanceConfigRepository configRepo = mock(TenantGovernanceConfigRepository.class);
        TenantMenuEntitlementRepository entitlementRepo = mock(TenantMenuEntitlementRepository.class);
        AuditEventRecorder auditRecorder = mock(AuditEventRecorder.class);

        when(entitlementRepo.findTenantMeta(TENANT_A)).thenReturn(Optional.of(
                new TenantMenuEntitlementRepository.TenantEntitlementMeta(
                        TENANT_A, "acme", "Acme Corp", "ACTIVE", null, EntitlementMode.CUSTOM, 0L)));
        when(configRepo.findPolicy(TENANT_A)).thenReturn(Optional.empty());
        when(configRepo.findQuota(TENANT_A)).thenReturn(Optional.of(
                new TenantQuota(TENANT_A, 5, 3, 10_737_418_240L, 100, 1L, FIXED_NOW, FIXED_NOW)));
        when(configRepo.countActiveUsers(TENANT_A)).thenReturn(5L);
        when(configRepo.countActiveRoles(TENANT_A)).thenReturn(3L);

        ManageTenantGovernanceConfigUseCase configUseCase = new ManageTenantGovernanceConfigUseCase(
                configRepo, entitlementRepo, FIXED_CLOCK, auditRecorder);
        var view = configUseCase.get(TENANT_A);
        assertThat(view.usedUsers()).isEqualTo(5L);
        assertThat(view.usedRoles()).isEqualTo(3L);
        assertThat(view.policy().minPasswordLength()).isEqualTo(8);

        configUseCase.update(new ManageTenantGovernanceConfigUseCase.UpdateGovernanceConfigCommand(
                ROOT_TENANT_ID, OPERATOR_ID, TENANT_A, 12, true, 5, 30, 240, true,
                "10.0.0.0/8", "Acme Portal", null, 50, 20, 21_474_836_480L, 200));
        verify(configRepo).upsertPolicy(any());
        verify(configRepo).upsertQuota(any());

        // Enforce maxUsers in CreateUserUseCase
        UserRepository userRepo = mock(UserRepository.class);
        TenantRepository tenantRepo = mock(TenantRepository.class);
        LoginProjectionOutboxPort projectionPort = mock(LoginProjectionOutboxPort.class);
        Tenant activeTenant = new Tenant(TENANT_A, "acme", "Acme", TenantStatus.ACTIVE, 1L, FIXED_NOW, FIXED_NOW);
        when(tenantRepo.findById(TENANT_A)).thenReturn(Optional.of(activeTenant));

        CreateUserUseCase createUserUseCase = new CreateUserUseCase(
                userRepo, tenantRepo, new AtomicLong(100)::incrementAndGet, FIXED_CLOCK,
                auditRecorder, projectionPort, null, configRepo);

        assertThatThrownBy(() -> createUserUseCase.create(new CreateUserCommand(
                TENANT_A, "Over Limit", IdentityType.USERNAME, "over_limit", "InitPass123!",
                null, null, null, null, null, "t-1", OPERATOR_ID)))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> {
                    PlatformGovernanceException pge = (PlatformGovernanceException) ex;
                    assertThat(pge.httpStatus()).isEqualTo(403);
                    assertThat(pge.errorCode()).isEqualTo("IAM_TENANT_QUOTA_EXCEEDED");
                });

        // Enforce maxRoles in CreateRoleUseCase
        RoleRepository roleRepo = mock(RoleRepository.class);
        when(roleRepo.findByCode(TENANT_A, "R_OVER")).thenReturn(Optional.empty());
        CreateRoleUseCase createRoleUseCase = new CreateRoleUseCase(
                roleRepo, tenantRepo, new AtomicLong(200)::incrementAndGet, FIXED_CLOCK,
                ROOT_TENANT_ID, auditRecorder, configRepo);

        assertThatThrownBy(() -> createRoleUseCase.create(new CreateRoleCommand(
                TENANT_A, "R_OVER", "Over Limit Role", null, "t-2", OPERATOR_ID)))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> {
                    PlatformGovernanceException pge = (PlatformGovernanceException) ex;
                    assertThat(pge.httpStatus()).isEqualTo(403);
                    assertThat(pge.errorCode()).isEqualTo("IAM_TENANT_QUOTA_EXCEEDED");
                });
    }

    @Test
    void disableUserPerformsJmlOffboardingCleanupForRolesAndAssignmentsAndBumpsAuthzVersion() {
        UserRepository userRepo = mock(UserRepository.class);
        TenantRepository tenantRepo = mock(TenantRepository.class);
        UserSessionRevocationPort sessionPort = mock(UserSessionRevocationPort.class);
        AuditEventRecorder auditRecorder = mock(AuditEventRecorder.class);
        LoginProjectionOutboxPort projectionPort = mock(LoginProjectionOutboxPort.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        UserDepartmentRepository userDeptRepo = mock(UserDepartmentRepository.class);
        TenantPermissionProvisioningPort authzPort = mock(TenantPermissionProvisioningPort.class);

        User active = new User(501L, TENANT_A, "bob", "Bob", null, null, null, null,
                UserStatus.ACTIVE, 1L, FIXED_NOW, FIXED_NOW);
        User disabled = new User(501L, TENANT_A, "bob", "Bob", null, null, null, null,
                UserStatus.DISABLED, 2L, FIXED_NOW, FIXED_NOW);
        Tenant tenant = new Tenant(TENANT_A, "acme", "Acme", TenantStatus.ACTIVE, 1L, FIXED_NOW, FIXED_NOW);

        when(userRepo.findById(TENANT_A, 501L)).thenReturn(Optional.of(active), Optional.of(disabled));
        when(userRepo.isPlatformAdmin(TENANT_A, 501L)).thenReturn(false);
        when(userRepo.findIdentitiesByUser(TENANT_A, 501L)).thenReturn(List.of());
        when(tenantRepo.findById(TENANT_A)).thenReturn(Optional.of(tenant));
        when(userRoleRepo.revokeAllActiveByUser(TENANT_A, 501L, FIXED_NOW)).thenReturn(2);
        when(userDeptRepo.revokeAllActiveByUser(TENANT_A, 501L, FIXED_NOW)).thenReturn(3);

        DisableUserUseCase useCase = new DisableUserUseCase(
                userRepo, tenantRepo, sessionPort, auditRecorder, projectionPort, FIXED_CLOCK,
                userRoleRepo, userDeptRepo, authzPort);
        useCase.disable(new DisableUserCommand(TENANT_A, 501L, 1L, "员工离职", "t-jml", OPERATOR_ID));

        verify(userRoleRepo).revokeAllActiveByUser(TENANT_A, 501L, FIXED_NOW);
        verify(userDeptRepo).revokeAllActiveByUser(TENANT_A, 501L, FIXED_NOW);
        verify(sessionPort).kickUserSessions(TENANT_A, 501L);
        verify(authzPort).bumpTenantPermissionVersion(TENANT_A, "USER_DISABLED_JML_CLEANUP:501");

        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditRecorder).record(captor.capture());
        assertThat(captor.getValue().detail()).containsEntry("revokedRoleCount", 2);
        assertThat(captor.getValue().detail()).containsEntry("revokedAssignmentCount", 3);
    }

    @Test
    void batchImportUsersReturnsItemizedReportAndEnforcesPerRowQuota() {
        CreateUserUseCase createUserUseCase = mock(CreateUserUseCase.class);
        when(createUserUseCase.create(any()))
                .thenReturn(new cc.ivera.iam.identity.application.model.CreateUserResult(1001L, UserStatus.ACTIVE, 0L))
                .thenThrow(PlatformGovernanceException.tenantQuotaExceeded("users", 10, 10));

        BatchImportUsersUseCase batchUseCase = new BatchImportUsersUseCase(createUserUseCase);
        var report = batchUseCase.importUsers(
                TENANT_A,
                OPERATOR_ID,
                "t-batch",
                List.of(
                        new BatchImportUsersUseCase.BatchUserRow("Alice", IdentityType.USERNAME, "alice_1", "InitPass123!", "a@x.com", null, null, null),
                        new BatchImportUsersUseCase.BatchUserRow("", IdentityType.USERNAME, "missing_name", null, null, null, null, null),
                        new BatchImportUsersUseCase.BatchUserRow("Bob", IdentityType.USERNAME, "bob_2", "InitPass123!", null, null, null, null)));

        assertThat(report.totalCount()).isEqualTo(3);
        assertThat(report.succeededCount()).isEqualTo(1);
        assertThat(report.failedCount()).isEqualTo(2);
        assertThat(report.items().get(0).success()).isTrue();
        assertThat(report.items().get(0).userId()).isEqualTo(1001L);
        assertThat(report.items().get(1).errorCode()).isEqualTo("IAM_BATCH_ROW_FAILED");
        assertThat(report.items().get(2).errorCode()).isEqualTo("IAM_TENANT_QUOTA_EXCEEDED");
    }
}
