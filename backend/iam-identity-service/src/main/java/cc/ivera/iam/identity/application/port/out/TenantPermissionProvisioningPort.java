package cc.ivera.iam.identity.application.port.out;

import java.util.List;

/**
 * Outbound port to provision default PEP resource/operation/permission entries
 * and grant them to the newly created tenant administrator role during bootstrap (DEF-061),
 * to invalidate cached authorization decisions after role lifecycle changes (DEF-174),
 * and to prune revoked API permissions on platform menu entitlement downgrade (SPEC 48 Phase 2).
 */
public interface TenantPermissionProvisioningPort {

    void provisionAdminPermissions(long tenantId, long adminRoleId);

    /**
     * Bumps the tenant permission version in iam-authorization-service so cached decisions
     * become stale. Must propagate failures: silently skipping the bump would keep serving
     * cached ALLOW decisions for deleted or disabled roles.
     */
    void bumpTenantPermissionVersion(long tenantId, String reason);

    /**
     * SPEC 48 Phase 2: prunes revoked menu-linked API permission codes across all roles of a
     * target tenant in {@code iam-authorization-service}.
     */
    default int pruneRevokedPermissions(long tenantId, List<String> revokedPermissionCodes, String reason) {
        return 0;
    }
}
