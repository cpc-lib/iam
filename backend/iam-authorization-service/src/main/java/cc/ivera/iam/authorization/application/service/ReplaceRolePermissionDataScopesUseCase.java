package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionDataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionDataScopeRepository.DataScopeBindingInput;
import cc.ivera.iam.common.web.json.NumericLong;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

public class ReplaceRolePermissionDataScopesUseCase {

    private final RolePermissionDataScopeRepository dataScopeRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;

    public ReplaceRolePermissionDataScopesUseCase(
            RolePermissionDataScopeRepository dataScopeRepository,
            PermissionVersionRepository permissionVersionRepository) {
        this(dataScopeRepository, permissionVersionRepository, null);
    }

    public ReplaceRolePermissionDataScopesUseCase(
            RolePermissionDataScopeRepository dataScopeRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache) {
        this.dataScopeRepository = Objects.requireNonNull(dataScopeRepository);
        this.permissionVersionRepository = Objects.requireNonNull(permissionVersionRepository);
        this.planCache = planCache;
    }

    @Transactional(rollbackFor = Exception.class)
    public Result replace(long tenantId, long rolePermissionId, List<DataScopeBindingInput> bindings, long expectedBindingVersion) {
        Objects.requireNonNull(bindings, "bindings must not be null");
        dataScopeRepository.replaceDataScopes(tenantId, rolePermissionId, bindings, expectedBindingVersion);
        long newPermissionVersion = permissionVersionRepository.incrementTenantPermissionVersion(
                tenantId, "ROLE_PERMISSION_DATA_SCOPE_REPLACE");
        if (planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return new Result(expectedBindingVersion + 1, newPermissionVersion);
    }

    public record Result(@NumericLong long bindingVersion, @NumericLong long permissionVersion) {
    }
}
