package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;

import java.util.Objects;

/**
 * Bumps the tenant permission version and evicts cached decision plans (DEF-174).
 * Invoked by iam-identity-service after role deletion/disable so cached ALLOW decisions
 * referencing the removed role become stale instead of continuing to authorize requests.
 */
public class BumpTenantPermissionVersionUseCase {

    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;

    public BumpTenantPermissionVersionUseCase(PermissionVersionRepository permissionVersionRepository) {
        this(permissionVersionRepository, null);
    }

    public BumpTenantPermissionVersionUseCase(
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache) {
        this.permissionVersionRepository = Objects.requireNonNull(permissionVersionRepository);
        this.planCache = planCache;
    }

    public long bump(long tenantId, String reason) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        long newVersion = permissionVersionRepository.incrementTenantPermissionVersion(
                tenantId, Objects.requireNonNull(reason, "reason must not be null"));
        if (planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return newVersion;
    }
}
