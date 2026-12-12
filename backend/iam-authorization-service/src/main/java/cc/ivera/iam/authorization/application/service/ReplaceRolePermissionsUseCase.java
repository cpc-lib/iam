package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionRepository;
import cc.ivera.iam.common.web.json.NumericLong;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

public class ReplaceRolePermissionsUseCase {

    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;

    public ReplaceRolePermissionsUseCase(
            RolePermissionRepository rolePermissionRepository,
            PermissionVersionRepository permissionVersionRepository) {
        this(rolePermissionRepository, permissionVersionRepository, null);
    }

    public ReplaceRolePermissionsUseCase(
            RolePermissionRepository rolePermissionRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache) {
        this.rolePermissionRepository = Objects.requireNonNull(rolePermissionRepository);
        this.permissionVersionRepository = Objects.requireNonNull(permissionVersionRepository);
        this.planCache = planCache;
    }

    @Transactional(rollbackFor = Exception.class)
    public Result replace(long tenantId, long roleId, List<Long> permissionIds, long expectedRoleVersion) {
        Objects.requireNonNull(permissionIds, "permissionIds must not be null");
        rolePermissionRepository.replacePermissions(tenantId, roleId, permissionIds, expectedRoleVersion);
        long newPermissionVersion = permissionVersionRepository.incrementTenantPermissionVersion(
                tenantId, "ROLE_PERMISSION_REPLACE");
        if (planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return new Result(roleId, expectedRoleVersion + 1, newPermissionVersion);
    }

    public record Result(long roleId, @NumericLong long roleVersion,
                         @NumericLong long permissionVersion) {
    }
}
