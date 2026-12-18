package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionRepository;
import cc.ivera.iam.common.web.json.NumericLong;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public class ReplaceRolePermissionsUseCase {

    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;
    private final AuditEventRecorder auditEventRecorder;

    public ReplaceRolePermissionsUseCase(
            RolePermissionRepository rolePermissionRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache,
            AuditEventRecorder auditEventRecorder) {
        this.rolePermissionRepository = Objects.requireNonNull(rolePermissionRepository);
        this.permissionVersionRepository = Objects.requireNonNull(permissionVersionRepository);
        this.planCache = planCache;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    public Result replace(long tenantId, long roleId, List<Long> permissionIds, long expectedRoleVersion) {
        return replace(tenantId, roleId, permissionIds, expectedRoleVersion, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Result replace(
            long tenantId, long roleId, List<Long> permissionIds, long expectedRoleVersion, Long operatorId) {
        Objects.requireNonNull(permissionIds, "permissionIds must not be null");
        rolePermissionRepository.replacePermissions(tenantId, roleId, permissionIds, expectedRoleVersion);
        long newPermissionVersion = permissionVersionRepository.incrementTenantPermissionVersion(
                tenantId, "ROLE_PERMISSION_REPLACE");
        if (operatorId != null) {
            auditEventRecorder.record(new AuditEvent(
                    tenantId,
                    operatorId,
                    "GRANT",
                    "ROLE_PERMISSION",
                    roleId,
                    Map.of("permissionCount", permissionIds.size()),
                    null,
                    null));
        }
        if (planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return new Result(roleId, expectedRoleVersion + 1, newPermissionVersion);
    }

    public record Result(long roleId, @NumericLong long roleVersion,
                         @NumericLong long permissionVersion) {
    }
}
