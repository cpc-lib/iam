package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.command.TenantBootstrapCommand;
import cc.ivera.iam.identity.application.model.TenantBootstrapResult;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.IdentityType;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.UserRole;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies TenantBootstrapUseCase creates default TENANT_ADMIN role, binds the
 * initial admin user, and provisions PEP permissions (DEF-061).
 */
class TenantBootstrapUseCaseTest {

    @Test
    void bootstrapCreatesTenantAdminRoleBindsUserAndProvisionsPermissions() {
        TenantRepository tenantRepo = Mockito.mock(TenantRepository.class);
        UserRepository userRepo = Mockito.mock(UserRepository.class);
        RoleRepository roleRepo = Mockito.mock(RoleRepository.class);
        UserRoleRepository userRoleRepo = Mockito.mock(UserRoleRepository.class);
        TenantPermissionProvisioningPort provisioningPort = Mockito.mock(TenantPermissionProvisioningPort.class);
        LoginProjectionOutboxPort loginProjectionOutboxPort = Mockito.mock(LoginProjectionOutboxPort.class);

        when(tenantRepo.findByCode("acme-corp")).thenReturn(Optional.empty());
        when(tenantRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(roleRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRoleRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AtomicLong seq = new AtomicLong(1000L);
        PositiveIdGenerator idGen = seq::incrementAndGet;
        Clock clock = Clock.fixed(Instant.parse("2026-12-10T00:00:00Z"), ZoneOffset.UTC);

        TenantBootstrapUseCase useCase = new TenantBootstrapUseCase(
                tenantRepo, userRepo, roleRepo, userRoleRepo, null,
                provisioningPort, idGen, clock, loginProjectionOutboxPort);

        TenantBootstrapResult result = useCase.bootstrap(new TenantBootstrapCommand(
                "acme-corp",
                "Acme Corp",
                IdentityType.USERNAME,
                "admin",
                "Acme Admin",
                "VeryStrongBootstrapPassword!2026",
                "trace-1"));

        assertThat(result.status()).isEqualTo(TenantStatus.ACTIVE);

        ArgumentCaptor<Role> roleCaptor = ArgumentCaptor.forClass(Role.class);
        verify(roleRepo).save(roleCaptor.capture());
        Role savedRole = roleCaptor.getValue();
        assertThat(savedRole.roleCode()).isEqualTo("TENANT_ADMIN");
        assertThat(savedRole.tenantId()).isEqualTo(result.tenantId());

        ArgumentCaptor<UserRole> bindingCaptor = ArgumentCaptor.forClass(UserRole.class);
        verify(userRoleRepo).save(bindingCaptor.capture());
        assertThat(bindingCaptor.getValue().roleId()).isEqualTo(savedRole.id());
        assertThat(bindingCaptor.getValue().tenantId()).isEqualTo(result.tenantId());

        verify(provisioningPort).provisionAdminPermissions(eq(result.tenantId()), eq(savedRole.id()));
        verify(tenantRepo).updateStatus(eq(result.tenantId()), eq(TenantStatus.ACTIVE), eq(0L));
        verify(loginProjectionOutboxPort).appendTenantChanged(
                new TenantProjectionCommand(result.tenantId(), "acme-corp", "ACTIVE"), clock.instant());
        ArgumentCaptor<IdentityProjectionCommand> identityEventCaptor =
                ArgumentCaptor.forClass(IdentityProjectionCommand.class);
        verify(loginProjectionOutboxPort).appendIdentityChanged(
                identityEventCaptor.capture(), eq(clock.instant()));
        assertThat(identityEventCaptor.getValue().tenantId()).isEqualTo(result.tenantId());
        assertThat(identityEventCaptor.getValue().tenantCode()).isEqualTo("acme-corp");
        assertThat(identityEventCaptor.getValue().identityType()).isEqualTo("USERNAME");
        assertThat(identityEventCaptor.getValue().identityKey()).isEqualTo("admin");
        assertThat(identityEventCaptor.getValue().userStatus()).isEqualTo("ACTIVE");
        assertThat(identityEventCaptor.getValue().tenantStatus()).isEqualTo("ACTIVE");
        assertThat(identityEventCaptor.getValue().identityStatus()).isEqualTo("ACTIVE");
        assertThat(identityEventCaptor.getValue().deleted()).isFalse();
    }
}
