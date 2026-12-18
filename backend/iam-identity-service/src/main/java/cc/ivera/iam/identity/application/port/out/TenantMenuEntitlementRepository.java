package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.EntitlementMode;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.domain.model.TenantMenuEntitlement;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface TenantMenuEntitlementRepository {

    List<TenantMenuEntitlement> findByTenantId(long tenantId);

    Optional<TenantEntitlementMeta> findTenantMeta(long tenantId);

    /**
     * Atomically replaces tenant menu entitlements, syncs projected {@code iam_menu} rows,
     * prunes revoked menus from all roles in the tenant, and optionally syncs {@code TENANT_ADMIN}
     * role menus within the target tenant's single-shard transaction.
     */
    SyncResult applyTenantEntitlements(
            long tenantId,
            List<TenantMenuEntitlement> entitlements,
            List<PlatformMenu> effectiveMenus,
            boolean syncTenantAdminMenus);

    boolean updateTenantEntitlementMeta(
            long tenantId,
            Long packageId,
            EntitlementMode entitlementMode,
            long expectedEntitlementVersion);

    List<Long> findTenantAdminAssignedPlatformMenuIds(long tenantId);

    Set<Long> findEntitledTenantMenuIds(long tenantId);

    record TenantEntitlementMeta(
            long tenantId,
            String tenantCode,
            String tenantName,
            String status,
            Long packageId,
            EntitlementMode entitlementMode,
            long entitlementVersion) {
    }

    record SyncResult(int syncedMenuCount, int prunedRoleMenuCount, boolean tenantAdminSynced) {
    }
}
