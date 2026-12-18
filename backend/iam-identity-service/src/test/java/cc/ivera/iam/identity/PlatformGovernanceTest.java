package cc.ivera.iam.identity;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.identity.application.port.out.PlatformMenuRepository;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.application.port.out.TenantPackageRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.service.AssignTenantMenusUseCase;
import cc.ivera.iam.identity.application.service.GetNavigationSchemaUseCase;
import cc.ivera.iam.identity.application.service.ManagePlatformMenuCatalogUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantPackageUseCase;
import cc.ivera.iam.identity.application.service.UpdateRoleMenusUseCase;
import cc.ivera.iam.identity.domain.model.EntitlementMode;
import cc.ivera.iam.identity.domain.model.Menu;
import cc.ivera.iam.identity.domain.model.MenuPublishStatus;
import cc.ivera.iam.identity.domain.model.MenuScope;
import cc.ivera.iam.identity.domain.model.MenuStatus;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import cc.ivera.iam.identity.domain.model.TenantMenuEntitlement;
import cc.ivera.iam.identity.domain.model.TenantPackage;
import cc.ivera.iam.identity.domain.model.UserRole;
import cc.ivera.iam.identity.domain.service.EntitlementDiffCalculator;
import cc.ivera.iam.identity.interfaces.http.IdentityExceptionHandler;
import cc.ivera.iam.identity.interfaces.http.PlatformAdminGuard;
import cc.ivera.iam.identity.interfaces.http.PlatformGovernanceController;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SPEC 48: Platform Super Admin Tenant Packages & Cross-Tenant Menu Entitlement Governance tests.
 */
class PlatformGovernanceTest {

    private static final long ROOT_TENANT_ID = 10001L;
    private static final long TARGET_TENANT_ID = 20002L;
    private static final long PLATFORM_ADMIN_USER_ID = 90001L;
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T00:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    private static PlatformMenu menu(long id, Long parentId, String key, MenuScope scope) {
        return new PlatformMenu(
                id,
                parentId,
                key,
                parentId == null ? "DIR" : "MENU",
                scope,
                key,
                "/" + key,
                null,
                "AppstoreOutlined",
                10,
                null,
                null,
                "ACTIVE",
                true,
                1L,
                FIXED_NOW,
                FIXED_NOW);
    }

    @Test
    void entitlementDiffCalculatorRejectsPlatformOnlyAndAutoIncludesAncestors() {
        PlatformMenu dirIdentity = menu(100L, null, "identity", MenuScope.TENANT_ASSIGNABLE);
        PlatformMenu pageUsers = menu(101L, 100L, "user-management", MenuScope.TENANT_ASSIGNABLE);
        PlatformMenu pageRoles = menu(102L, 100L, "role-management", MenuScope.TENANT_ASSIGNABLE);
        PlatformMenu platformTenants = menu(200L, null, "tenant-management", MenuScope.PLATFORM_ONLY);
        List<PlatformMenu> catalog = List.of(dirIdentity, pageUsers, pageRoles, platformTenants);

        assertThatThrownBy(() -> EntitlementDiffCalculator.compute(catalog, List.of(200L), List.of()))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> {
                    PlatformGovernanceException pge = (PlatformGovernanceException) ex;
                    assertThat(pge.httpStatus()).isEqualTo(403);
                    assertThat(pge.errorCode()).isEqualTo("IAM_PLATFORM_ONLY_MENU_FORBIDDEN");
                });

        var diff = EntitlementDiffCalculator.compute(catalog, List.of(101L), List.of(100L, 102L));
        assertThat(diff.effectiveMenuIds()).containsExactlyInAnyOrder(100L, 101L);
        assertThat(diff.addedMenuIds()).containsExactly(101L);
        assertThat(diff.removedMenuIds()).containsExactly(102L);
    }

    @Test
    void assignTenantMenusProtectsRootChecksVersionRequiresRevokeReasonAndRecordsAudit() {
        TenantMenuEntitlementRepository entitlementRepo = mock(TenantMenuEntitlementRepository.class);
        PlatformMenuRepository catalogRepo = mock(PlatformMenuRepository.class);
        TenantPackageRepository packageRepo = mock(TenantPackageRepository.class);
        AuditEventRecorder auditRecorder = mock(AuditEventRecorder.class);
        AtomicLong seq = new AtomicLong(50000L);
        PositiveIdGenerator idGenerator = seq::incrementAndGet;

        AssignTenantMenusUseCase useCase = new AssignTenantMenusUseCase(
                entitlementRepo, catalogRepo, packageRepo, idGenerator, FIXED_CLOCK, ROOT_TENANT_ID, auditRecorder);

        // 1. Root tenant protected (403 IAM_ROOT_TENANT_PROTECTED)
        assertThatThrownBy(() -> useCase.assign(new AssignTenantMenusUseCase.AssignTenantMenusCommand(
                ROOT_TENANT_ID, PLATFORM_ADMIN_USER_ID, ROOT_TENANT_ID, 0L,
                EntitlementMode.CUSTOM, null, List.of(101L), true, "test")))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> {
                    PlatformGovernanceException pge = (PlatformGovernanceException) ex;
                    assertThat(pge.httpStatus()).isEqualTo(403);
                    assertThat(pge.errorCode()).isEqualTo("IAM_ROOT_TENANT_PROTECTED");
                });

        // 2. Optimistic lock conflict (409 IAM_TENANT_ENTITLEMENT_VERSION_CONFLICT)
        when(entitlementRepo.findTenantMeta(TARGET_TENANT_ID)).thenReturn(Optional.of(
                new TenantMenuEntitlementRepository.TenantEntitlementMeta(
                        TARGET_TENANT_ID, "acme", "Acme Corp", "ACTIVE", null, EntitlementMode.CUSTOM, 3L)));

        assertThatThrownBy(() -> useCase.assign(new AssignTenantMenusUseCase.AssignTenantMenusCommand(
                ROOT_TENANT_ID, PLATFORM_ADMIN_USER_ID, TARGET_TENANT_ID, 2L,
                EntitlementMode.CUSTOM, null, List.of(101L), true, "stale")))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> {
                    PlatformGovernanceException pge = (PlatformGovernanceException) ex;
                    assertThat(pge.httpStatus()).isEqualTo(409);
                    assertThat(pge.errorCode()).isEqualTo("IAM_TENANT_ENTITLEMENT_VERSION_CONFLICT");
                });

        // 3. Revocation without reason is rejected
        PlatformMenu dirIdentity = menu(100L, null, "identity", MenuScope.TENANT_ASSIGNABLE);
        PlatformMenu pageUsers = menu(101L, 100L, "user-management", MenuScope.TENANT_ASSIGNABLE);
        PlatformMenu pageRoles = menu(102L, 100L, "role-management", MenuScope.TENANT_ASSIGNABLE);
        when(catalogRepo.findAll(null, null)).thenReturn(List.of(dirIdentity, pageUsers, pageRoles));
        when(entitlementRepo.findByTenantId(TARGET_TENANT_ID)).thenReturn(List.of(
                new TenantMenuEntitlement(1L, TARGET_TENANT_ID, 100L, "identity", "DIRECT_GRANT", PLATFORM_ADMIN_USER_ID, FIXED_NOW, 3L),
                new TenantMenuEntitlement(2L, TARGET_TENANT_ID, 101L, "user-management", "DIRECT_GRANT", PLATFORM_ADMIN_USER_ID, FIXED_NOW, 3L),
                new TenantMenuEntitlement(3L, TARGET_TENANT_ID, 102L, "role-management", "DIRECT_GRANT", PLATFORM_ADMIN_USER_ID, FIXED_NOW, 3L)));

        assertThatThrownBy(() -> useCase.assign(new AssignTenantMenusUseCase.AssignTenantMenusCommand(
                ROOT_TENANT_ID, PLATFORM_ADMIN_USER_ID, TARGET_TENANT_ID, 3L,
                EntitlementMode.CUSTOM, null, List.of(101L), true, "   ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("reason");

        // 4. Happy path PACKAGE assignment with reason + cascading prune + audit
        TenantPackage stdPkg = new TenantPackage(
                7001L, "STANDARD", "标准版", "基础套餐", 50, 10_737_418_240L, "ACTIVE", 1L, FIXED_NOW, FIXED_NOW);
        when(packageRepo.findById(7001L)).thenReturn(Optional.of(stdPkg));
        when(packageRepo.findMenuIdsByPackageId(7001L)).thenReturn(List.of(101L));
        when(entitlementRepo.applyTenantEntitlements(eq(TARGET_TENANT_ID), anyList(), anyList(), eq(true)))
                .thenReturn(new TenantMenuEntitlementRepository.SyncResult(2, 1, true));
        when(entitlementRepo.updateTenantEntitlementMeta(TARGET_TENANT_ID, 7001L, EntitlementMode.PACKAGE, 3L))
                .thenReturn(true);

        var result = useCase.assign(new AssignTenantMenusUseCase.AssignTenantMenusCommand(
                ROOT_TENANT_ID, PLATFORM_ADMIN_USER_ID, TARGET_TENANT_ID, 3L,
                EntitlementMode.PACKAGE, 7001L, null, true, "降配至标准版"));

        assertThat(result.entitlementMode()).isEqualTo(EntitlementMode.PACKAGE);
        assertThat(result.packageId()).isEqualTo(7001L);
        assertThat(result.entitlementVersion()).isEqualTo(4L);
        assertThat(result.effectiveMenuCount()).isEqualTo(2);
        assertThat(result.removedMenuIds()).containsExactly(102L);
        assertThat(result.prunedRoleMenuCount()).isEqualTo(1);
        assertThat(result.tenantAdminSynced()).isTrue();

        ArgumentCaptor<AuditEvent> auditCaptor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(auditRecorder).record(auditCaptor.capture());
        assertThat(auditCaptor.getValue().action()).isEqualTo("ASSIGN_MENUS");
        assertThat(auditCaptor.getValue().resourceType()).isEqualTo("TENANT_ENTITLEMENT");
        assertThat(auditCaptor.getValue().resourceId()).isEqualTo(TARGET_TENANT_ID);
    }

    @Test
    void navigationEnforcesFailClosedEntitlementBoundaryWithoutTenantAdminFallback() {
        MenuRepository menuRepo = mock(MenuRepository.class);
        UserRoleRepository userRoleRepo = mock(UserRoleRepository.class);
        RoleRepository roleRepo = mock(RoleRepository.class);
        TenantMenuEntitlementRepository entitlementRepo = mock(TenantMenuEntitlementRepository.class);

        Role tenantAdminRole = new Role(
                3001L, TARGET_TENANT_ID, "TENANT_ADMIN", "租户管理员", null, 100, RoleStatus.ACTIVE, 1L, FIXED_NOW, FIXED_NOW);
        when(userRoleRepo.findActiveByUser(TARGET_TENANT_ID, 8001L))
                .thenReturn(List.of(new UserRole(
                        1L, TARGET_TENANT_ID, 8001L, 3001L, UserRole.Status.ACTIVE, FIXED_NOW, null, 1L)));
        when(roleRepo.findById(TARGET_TENANT_ID, 3001L)).thenReturn(Optional.of(tenantAdminRole));

        // Tenant has entitlementVersion=1 enforced, zero entitled menus, and user's role menus are empty.
        when(entitlementRepo.findByTenantId(TARGET_TENANT_ID)).thenReturn(List.of());
        when(entitlementRepo.findTenantMeta(TARGET_TENANT_ID)).thenReturn(Optional.of(
                new TenantMenuEntitlementRepository.TenantEntitlementMeta(
                        TARGET_TENANT_ID, "acme", "Acme Corp", "ACTIVE", null, EntitlementMode.CUSTOM, 1L)));
        when(menuRepo.findPublishedActiveByUser(TARGET_TENANT_ID, 8001L)).thenReturn(List.of());
        when(menuRepo.findPublishedActive(TARGET_TENANT_ID)).thenReturn(List.of(
                new Menu(4001L, TARGET_TENANT_ID, null, "user-management", "用户管理", "/identity/users",
                        "UserOutlined", 1, MenuStatus.ACTIVE, MenuPublishStatus.PUBLISHED,
                        "user:read", "UsersPage", true, 1L, FIXED_NOW, FIXED_NOW)));

        GetNavigationSchemaUseCase navUseCase = new GetNavigationSchemaUseCase(
                menuRepo, userRoleRepo, roleRepo, entitlementRepo, ROOT_TENANT_ID);

        // Must be strictly empty (Fail-Closed: NO TENANT_ADMIN fallback to findPublishedActive!)
        assertThat(navUseCase.getSchema(TARGET_TENANT_ID, 8001L)).isEmpty();
    }

    @Test
    void updateRoleMenusRejectsMenusOutsideTenantEntitlementCeiling() {
        RoleRepository roleRepo = mock(RoleRepository.class);
        TenantMenuEntitlementRepository entitlementRepo = mock(TenantMenuEntitlementRepository.class);

        Role customRole = new Role(
                3002L, TARGET_TENANT_ID, "OPS_MANAGER", "运营经理", null, 10, RoleStatus.ACTIVE, 1L, FIXED_NOW, FIXED_NOW);
        when(roleRepo.findById(TARGET_TENANT_ID, 3002L)).thenReturn(Optional.of(customRole));
        when(entitlementRepo.findTenantMeta(TARGET_TENANT_ID)).thenReturn(Optional.of(
                new TenantMenuEntitlementRepository.TenantEntitlementMeta(
                        TARGET_TENANT_ID, "acme", "Acme Corp", "ACTIVE", 7001L, EntitlementMode.PACKAGE, 2L)));
        when(entitlementRepo.findEntitledTenantMenuIds(TARGET_TENANT_ID)).thenReturn(Set.of(4001L, 4002L));

        UpdateRoleMenusUseCase useCase = new UpdateRoleMenusUseCase(roleRepo, entitlementRepo, ROOT_TENANT_ID);

        assertThatThrownBy(() -> useCase.updateRoleMenus(TARGET_TENANT_ID, 3002L, List.of(4001L, 9999L)))
                .isInstanceOf(PlatformGovernanceException.class)
                .satisfies(ex -> {
                    PlatformGovernanceException pge = (PlatformGovernanceException) ex;
                    assertThat(pge.httpStatus()).isEqualTo(403);
                    assertThat(pge.errorCode()).isEqualTo("IAM_TENANT_MENU_EXCEEDS_ENTITLEMENT");
                });
    }

    @Test
    void platformGovernanceControllerEnforcesThreeFactorGuardAndSerializes64BitIdsAsStrings() throws Exception {
        UserRepository userRepo = mock(UserRepository.class);
        ManagePlatformMenuCatalogUseCase catalogUseCase = mock(ManagePlatformMenuCatalogUseCase.class);
        ManageTenantPackageUseCase packageUseCase = mock(ManageTenantPackageUseCase.class);
        AssignTenantMenusUseCase assignUseCase = mock(AssignTenantMenusUseCase.class);

        PlatformAdminGuard guard = new PlatformAdminGuard(userRepo, ROOT_TENANT_ID);
        PlatformGovernanceController controller = new PlatformGovernanceController(
                guard, catalogUseCase, packageUseCase, assignUseCase);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new IdentityExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(new ObjectMapper().findAndRegisterModules()))
                .build();

        // Non-root tenant is rejected with 403 IAM_PLATFORM_ADMIN_REQUIRED
        TrustedRequestContext ordinaryCtx = new TrustedRequestContext(
                TARGET_TENANT_ID, 8001L, 7001L, "tok-ordinary-1", "req-ordinary-1", FIXED_NOW.plusSeconds(300));
        mockMvc.perform(get("/admin/v1/platform/tenants/{tenantId}/menus", TARGET_TENANT_ID)
                        .accept(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ordinaryCtx))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_PLATFORM_ADMIN_REQUIRED"));

        // Root tenant SUPER_ADMIN succeeds and returns 64-bit IDs as decimal strings
        TrustedRequestContext rootCtx = new TrustedRequestContext(
                ROOT_TENANT_ID, PLATFORM_ADMIN_USER_ID, 7002L, "tok-root-1", "req-root-1", FIXED_NOW.plusSeconds(300));
        when(userRepo.isPlatformAdmin(ROOT_TENANT_ID, PLATFORM_ADMIN_USER_ID)).thenReturn(true);
        PlatformMenu m1 = menu(9007199254740993L, null, "identity", MenuScope.TENANT_ASSIGNABLE);
        when(assignUseCase.getTenantMenuView(TARGET_TENANT_ID)).thenReturn(
                new AssignTenantMenusUseCase.TenantMenuView(
                        TARGET_TENANT_ID,
                        "acme",
                        "Acme Corp",
                        7001L,
                        EntitlementMode.PACKAGE,
                        2L,
                        List.of(m1),
                        List.of(9007199254740993L),
                        List.of(9007199254740993L)));

        mockMvc.perform(get("/admin/v1/platform/tenants/{tenantId}/menus", TARGET_TENANT_ID)
                        .accept(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, rootCtx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tenantId").value(String.valueOf(TARGET_TENANT_ID)))
                .andExpect(jsonPath("$.data.packageId").value("7001"))
                .andExpect(jsonPath("$.data.entitlementVersion").value(2))
                .andExpect(jsonPath("$.data.assignableMenuTree[0].id").value("9007199254740993"))
                .andExpect(jsonPath("$.data.entitledPlatformMenuIds[0]").value("9007199254740993"));
    }
}
