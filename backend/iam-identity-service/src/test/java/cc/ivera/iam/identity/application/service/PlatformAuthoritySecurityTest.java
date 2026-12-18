package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.command.BindUserRoleCommand;
import cc.ivera.iam.identity.application.command.CreateRoleCommand;
import cc.ivera.iam.identity.application.command.DisableUserCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserStatus;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcUserRepository;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DEF-167 regression tests: platform authority must derive from the root tenant plus the
 * SUPER_ADMIN role binding, never from a role code alone, a hard-coded username, or a
 * tenant-minted reserved role code.
 */
class PlatformAuthoritySecurityTest {

    private static final long ROOT_TENANT_ID = 10001L;
    private static final long ORDINARY_TENANT_ID = 20001L;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-13T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void isPlatformAdminRequiresRootTenantMembership() {
        IdentityPersistenceMapper mapper = mock(IdentityPersistenceMapper.class);
        when(mapper.countUserRolesByCode(ROOT_TENANT_ID, 7L, "SUPER_ADMIN")).thenReturn(1);
        when(mapper.countUserRolesByCode(ORDINARY_TENANT_ID, 7L, "SUPER_ADMIN")).thenReturn(1);
        JdbcUserRepository repository = new JdbcUserRepository(mapper, null, null, ROOT_TENANT_ID);

        assertThat(repository.isPlatformAdmin(ROOT_TENANT_ID, 7L)).isTrue();
        assertThat(repository.isPlatformAdmin(ORDINARY_TENANT_ID, 7L))
                .as("SUPER_ADMIN role code outside the root tenant must not grant platform authority")
                .isFalse();
    }

    @Test
    void isPlatformAdminFailsClosedWhenRootTenantNotConfigured() {
        IdentityPersistenceMapper mapper = mock(IdentityPersistenceMapper.class);
        when(mapper.countUserRolesByCode(anyLong(), anyLong(), eq("SUPER_ADMIN"))).thenReturn(1);
        JdbcUserRepository repository = new JdbcUserRepository(mapper);

        assertThat(repository.isPlatformAdmin(ROOT_TENANT_ID, 7L)).isFalse();
    }

    @Test
    void isTenantAdminDerivesOnlyFromTenantAdminRoleBinding() {
        IdentityPersistenceMapper mapper = mock(IdentityPersistenceMapper.class);
        User namedTenantAdmin = new User(9L, ORDINARY_TENANT_ID, "tenant_admin", "Admin", null, null,
                UserStatus.ACTIVE, 0L, CLOCK.instant(), CLOCK.instant());
        User firstCreatedUser = new User(3L, ORDINARY_TENANT_ID, "someone", "Someone", null, null,
                UserStatus.ACTIVE, 0L, CLOCK.instant(), CLOCK.instant());
        when(mapper.selectUserById(ORDINARY_TENANT_ID, 9L)).thenReturn(namedTenantAdmin);
        when(mapper.selectUserById(ORDINARY_TENANT_ID, 3L)).thenReturn(firstCreatedUser);
        when(mapper.countTenantAdminRolesByUser(ORDINARY_TENANT_ID, 9L)).thenReturn(0);
        when(mapper.countTenantAdminRolesByUser(ORDINARY_TENANT_ID, 3L)).thenReturn(0);
        JdbcUserRepository repository = new JdbcUserRepository(mapper, null, null, ROOT_TENANT_ID);

        assertThat(repository.isTenantAdmin(ORDINARY_TENANT_ID, 9L))
                .as("username tenant_admin alone must no longer grant administrator rights")
                .isFalse();
        assertThat(repository.isTenantAdmin(ORDINARY_TENANT_ID, 3L))
                .as("MIN(user_id) heuristic must no longer grant administrator rights")
                .isFalse();

        when(mapper.countTenantAdminRolesByUser(ORDINARY_TENANT_ID, 9L)).thenReturn(1);
        assertThat(repository.isTenantAdmin(ORDINARY_TENANT_ID, 9L)).isTrue();
    }

    @Test
    void createRoleRejectsReservedCodeOutsideRootTenant() {
        RoleRepository roleRepository = mock(RoleRepository.class);
        TenantRepository tenantRepository = activeTenantRepository(ORDINARY_TENANT_ID);
        CreateRoleUseCase useCase = new CreateRoleUseCase(
                roleRepository, tenantRepository, mock(PositiveIdGenerator.class), CLOCK, ROOT_TENANT_ID,
                mock(AuditEventRecorder.class));
        CreateRoleCommand command = new CreateRoleCommand(
                ORDINARY_TENANT_ID, "SUPER_ADMIN", "Local Super Admin", null, "trace-1", null);

        assertThatThrownBy(() -> useCase.create(command))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("reserved platform role code");
        verify(roleRepository, never()).save(Mockito.any());
    }

    @Test
    void createRoleAllowsReservedCodeInsideRootTenant() {
        RoleRepository roleRepository = mock(RoleRepository.class);
        when(roleRepository.findByCode(ROOT_TENANT_ID, "SUPER_ADMIN")).thenReturn(Optional.empty());
        TenantRepository tenantRepository = activeTenantRepository(ROOT_TENANT_ID);
        PositiveIdGenerator idGenerator = mock(PositiveIdGenerator.class);
        when(idGenerator.nextId()).thenReturn(555L);
        AuditEventRecorder auditEventRecorder = mock(AuditEventRecorder.class);
        CreateRoleUseCase useCase = new CreateRoleUseCase(
                roleRepository, tenantRepository, idGenerator, CLOCK, ROOT_TENANT_ID,
                auditEventRecorder);
        CreateRoleCommand command = new CreateRoleCommand(
                ROOT_TENANT_ID, "SUPER_ADMIN", "Platform Super Admin", null, "trace-2", 77L);

        var result = useCase.create(command);

        assertThat(result.roleId()).isEqualTo(555L);
        verify(roleRepository).save(Mockito.any(Role.class));
        verify(auditEventRecorder).record(new AuditEvent(
                ROOT_TENANT_ID,
                77L,
                "CREATE",
                "ROLE",
                555L,
                Map.of("roleCode", "SUPER_ADMIN"),
                null,
                null));
    }

    @Test
    void bindUserRoleRejectsReservedRoleOutsideRootTenant() {
        UserRepository userRepository = mock(UserRepository.class);
        RoleRepository roleRepository = mock(RoleRepository.class);
        UserRoleRepository userRoleRepository = mock(UserRoleRepository.class);
        User user = new User(11L, ORDINARY_TENANT_ID, "victim", "Victim", null, null,
                UserStatus.ACTIVE, 0L, CLOCK.instant(), CLOCK.instant());
        Role reservedRole = new Role(21L, ORDINARY_TENANT_ID, "SUPER_ADMIN", "Local Super", null, 0,
                RoleStatus.ACTIVE, 0L, CLOCK.instant(), CLOCK.instant());
        when(userRepository.findById(ORDINARY_TENANT_ID, 11L)).thenReturn(Optional.of(user));
        when(roleRepository.findById(ORDINARY_TENANT_ID, 21L)).thenReturn(Optional.of(reservedRole));
        BindUserRoleUseCase useCase = new BindUserRoleUseCase(
                userRoleRepository, userRepository, roleRepository,
                mock(PositiveIdGenerator.class), CLOCK, null, ROOT_TENANT_ID,
                mock(AuditEventRecorder.class));

        assertThatThrownBy(() -> useCase.bind(
                new BindUserRoleCommand(ORDINARY_TENANT_ID, 11L, 21L, 0L, "trace-3", null)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("reserved platform role code");
        verify(userRoleRepository, never()).save(Mockito.any());
    }

    @Test
    void disableUserProtectsPlatformAdminByRoleNotUsername() {
        UserRepository userRepository = mock(UserRepository.class);
        UserSessionRevocationPort revocationPort = mock(UserSessionRevocationPort.class);
        AuditEventRecorder auditEventRecorder = mock(AuditEventRecorder.class);
        User superAdmin = new User(31L, ROOT_TENANT_ID, "root-admin", "Root Admin", null, null,
                UserStatus.ACTIVE, 1L, CLOCK.instant(), CLOCK.instant());
        User impersonator = new User(32L, ORDINARY_TENANT_ID, "superadmin", "Impersonator", null, null,
                UserStatus.ACTIVE, 1L, CLOCK.instant(), CLOCK.instant());
        when(userRepository.findById(ROOT_TENANT_ID, 31L)).thenReturn(Optional.of(superAdmin));
        when(userRepository.findById(ORDINARY_TENANT_ID, 32L)).thenReturn(Optional.of(impersonator));
        when(userRepository.isPlatformAdmin(ROOT_TENANT_ID, 31L)).thenReturn(true);
        when(userRepository.isPlatformAdmin(ORDINARY_TENANT_ID, 32L)).thenReturn(false);
        DisableUserUseCase useCase = new DisableUserUseCase(
                userRepository, activeTenantRepository(ORDINARY_TENANT_ID), revocationPort,
                auditEventRecorder, mock(LoginProjectionOutboxPort.class), CLOCK);

        assertThatThrownBy(() -> useCase.disable(
                new DisableUserCommand(ROOT_TENANT_ID, 31L, 0L, "maintenance", "trace-4", 77L)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("超级系统管理员");

        var result = useCase.disable(new DisableUserCommand(ORDINARY_TENANT_ID, 32L, 0L, "cleanup", "trace-5", 77L));
        assertThat(result.userId()).isEqualTo(32L);
        verify(userRepository).updateStatus(
                eq(ORDINARY_TENANT_ID), eq(32L), eq(UserStatus.DISABLED), Mockito.anyLong());
        verify(auditEventRecorder).record(new AuditEvent(
                ORDINARY_TENANT_ID,
                77L,
                "DISABLE",
                "USER",
                32L,
                Map.of("reason", "cleanup"),
                null,
                null));
    }

    private TenantRepository activeTenantRepository(long tenantId) {
        TenantRepository tenantRepository = mock(TenantRepository.class);
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(new Tenant(
                tenantId, "tenant-" + tenantId, "Tenant " + tenantId,
                TenantStatus.ACTIVE, 0L, CLOCK.instant(), CLOCK.instant())));
        return tenantRepository;
    }
}
