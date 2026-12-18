package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.domain.model.Role;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

public class DeleteRoleUseCase {

    private final RoleRepository roleRepository;
    private final TenantPermissionProvisioningPort permissionProvisioningPort;
    private final AuditEventRecorder auditEventRecorder;

    public DeleteRoleUseCase(
            RoleRepository roleRepository,
            TenantPermissionProvisioningPort permissionProvisioningPort,
            AuditEventRecorder auditEventRecorder) {
        this.roleRepository = Objects.requireNonNull(roleRepository, "roleRepository must not be null");
        this.permissionProvisioningPort = permissionProvisioningPort;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    public void delete(long callerTenantId, long roleId, Long expectedVersion) {
        delete(callerTenantId, null, roleId, expectedVersion);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long callerTenantId, Long callerUserId, long roleId, Long expectedVersion) {
        Role role = roleRepository.findById(callerTenantId, roleId)
                .orElseGet(() -> {
                    Long rTenant = roleRepository.findTenantIdByRoleId(roleId);
                    if (rTenant != null && rTenant > 0) {
                        return roleRepository.findById(rTenant, roleId).orElse(null);
                    }
                    return null;
                });
        if (role == null) {
            throw new IllegalArgumentException("角色不存在 (ID: " + roleId + ")");
        }
        if (role.tenantId() != callerTenantId) {
            throw new SecurityException("无权删除非本租户创建的角色 (所属租户: " + role.tenantId() + ")");
        }
        roleRepository.delete(role.tenantId(), roleId, expectedVersion);
        if (callerUserId != null && callerUserId > 0) {
            auditEventRecorder.record(new AuditEvent(
                    role.tenantId(),
                    callerUserId,
                    "DELETE",
                    "ROLE",
                    roleId,
                    null,
                    null,
                    null));
        }
        // DEF-174: invalidate cached authorization decisions so the deleted role stops
        // authorizing requests; failures propagate (Fail-Closed).
        if (permissionProvisioningPort != null) {
            permissionProvisioningPort.bumpTenantPermissionVersion(role.tenantId(), "ROLE_DELETED");
        }
    }
}
