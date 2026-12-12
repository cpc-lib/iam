package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.authorization.application.port.out.TeamRolePermissionRepository;
import cc.ivera.iam.common.web.json.NumericLong;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

public class ReplaceTeamRolePermissionsUseCase {

    private final TeamRolePermissionRepository teamRolePermissionRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;

    public ReplaceTeamRolePermissionsUseCase(
            TeamRolePermissionRepository teamRolePermissionRepository,
            PermissionVersionRepository permissionVersionRepository) {
        this(teamRolePermissionRepository, permissionVersionRepository, null);
    }

    public ReplaceTeamRolePermissionsUseCase(
            TeamRolePermissionRepository teamRolePermissionRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache) {
        this.teamRolePermissionRepository = Objects.requireNonNull(teamRolePermissionRepository);
        this.permissionVersionRepository = Objects.requireNonNull(permissionVersionRepository);
        this.planCache = planCache;
    }

    @Transactional(rollbackFor = Exception.class)
    public Result replace(long tenantId, long teamRoleId, List<Long> permissionIds, long expectedVersion) {
        Objects.requireNonNull(permissionIds, "permissionIds must not be null");
        teamRolePermissionRepository.replacePermissions(tenantId, teamRoleId, permissionIds, expectedVersion);
        long newPermissionVersion = permissionVersionRepository.incrementTenantPermissionVersion(
                tenantId, "TEAM_ROLE_PERMISSION_REPLACE");
        if (planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return new Result(expectedVersion + 1, newPermissionVersion);
    }

    public record Result(@NumericLong long bindingVersion, @NumericLong long permissionVersion) {
    }
}
