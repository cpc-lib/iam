package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;

import java.util.List;
import java.util.Objects;

/**
 * SPEC 48 Phase 2: prunes revoked menu-linked API permissions across all roles of a target tenant
 * and evicts cached authorization plans when platform super admin revokes tenant menu entitlements.
 */
public class SyncTenantEntitlementPermissionsUseCase {

    private final TenantPermissionBootstrapRepository repository;
    private final AuthorizationPlanCache planCache;

    public SyncTenantEntitlementPermissionsUseCase(
            TenantPermissionBootstrapRepository repository,
            AuthorizationPlanCache planCache) {
        this.repository = Objects.requireNonNull(repository);
        this.planCache = planCache;
    }

    public int pruneRevokedPermissions(long tenantId, List<String> revokedPermissionCodes, String reason) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (revokedPermissionCodes == null || revokedPermissionCodes.isEmpty()) {
            return 0;
        }
        int pruned = repository.pruneRevokedPermissionCodes(tenantId, revokedPermissionCodes, reason);
        if (pruned > 0 && planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return pruned;
    }
}
