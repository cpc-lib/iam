package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DEF-174 regression tests: role deletion/disable must invalidate cached authorization
 * decisions via the tenant permission version bump, and bump failures must surface.
 */
class RoleLifecycleCacheInvalidationTest {

    private static final long TENANT_ID = 20001L;
    private static final Instant NOW = Instant.parse("2026-12-13T00:00:00Z");

    private Role activeRole() {
        return new Role(21L, TENANT_ID, "AUDITOR", "Auditor", null, 0,
                RoleStatus.ACTIVE, 3L, NOW, NOW);
    }

    @Test
    void disableRoleBumpsTenantPermissionVersion() {
        RoleRepository roleRepository = mock(RoleRepository.class);
        TenantPermissionProvisioningPort port = mock(TenantPermissionProvisioningPort.class);
        AuditEventRecorder auditEventRecorder = mock(AuditEventRecorder.class);
        when(roleRepository.findById(TENANT_ID, 21L)).thenReturn(Optional.of(activeRole()));
        DisableRoleUseCase useCase = new DisableRoleUseCase(roleRepository, port, auditEventRecorder);

        useCase.disable(TENANT_ID, 555L, 21L, 3L);

        verify(roleRepository).updateStatus(eq(TENANT_ID), eq(21L), eq(RoleStatus.DISABLED), eq(3L));
        verify(port).bumpTenantPermissionVersion(TENANT_ID, "ROLE_DISABLED");
        verify(auditEventRecorder).record(new AuditEvent(
                TENANT_ID,
                555L,
                "DISABLE",
                "ROLE",
                21L,
                null,
                null,
                null));
    }

    @Test
    void deleteRoleBumpsTenantPermissionVersion() {
        RoleRepository roleRepository = mock(RoleRepository.class);
        TenantPermissionProvisioningPort port = mock(TenantPermissionProvisioningPort.class);
        AuditEventRecorder auditEventRecorder = mock(AuditEventRecorder.class);
        when(roleRepository.findById(TENANT_ID, 21L)).thenReturn(Optional.of(activeRole()));
        DeleteRoleUseCase useCase = new DeleteRoleUseCase(roleRepository, port, auditEventRecorder);

        useCase.delete(TENANT_ID, 555L, 21L, 3L);

        verify(roleRepository).delete(TENANT_ID, 21L, 3L);
        verify(port).bumpTenantPermissionVersion(TENANT_ID, "ROLE_DELETED");
        verify(auditEventRecorder).record(new AuditEvent(
                TENANT_ID,
                555L,
                "DELETE",
                "ROLE",
                21L,
                null,
                null,
                null));
    }

    @Test
    void bumpFailurePropagatesInsteadOfSilentDegradation() {
        RoleRepository roleRepository = mock(RoleRepository.class);
        TenantPermissionProvisioningPort port = mock(TenantPermissionProvisioningPort.class);
        when(roleRepository.findById(TENANT_ID, 21L)).thenReturn(Optional.of(activeRole()));
        doThrow(new IllegalStateException("authorization service unavailable"))
                .when(port).bumpTenantPermissionVersion(anyLong(), anyString());
        DeleteRoleUseCase useCase =
                new DeleteRoleUseCase(roleRepository, port, mock(AuditEventRecorder.class));

        assertThatThrownBy(() -> useCase.delete(TENANT_ID, 21L, 3L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("authorization service unavailable");
    }

    @Test
    void crossTenantRoleDeletionNeverBumpsCallerTenantVersion() {
        RoleRepository roleRepository = mock(RoleRepository.class);
        TenantPermissionProvisioningPort port = mock(TenantPermissionProvisioningPort.class);
        Role foreignRole = new Role(21L, 9999L, "AUDITOR", "Auditor", null, 0,
                RoleStatus.ACTIVE, 3L, NOW, NOW);
        when(roleRepository.findById(20001L, 21L)).thenReturn(Optional.of(foreignRole));
        DeleteRoleUseCase useCase =
                new DeleteRoleUseCase(roleRepository, port, mock(AuditEventRecorder.class));

        assertThatThrownBy(() -> useCase.delete(20001L, 21L, 3L))
                .isInstanceOf(SecurityException.class);
        verify(roleRepository, never()).delete(anyLong(), anyLong(), anyLong());
        verify(port, never()).bumpTenantPermissionVersion(anyLong(), anyString());
    }
}
