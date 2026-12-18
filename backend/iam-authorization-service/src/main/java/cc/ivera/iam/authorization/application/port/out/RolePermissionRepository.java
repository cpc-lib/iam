package cc.ivera.iam.authorization.application.port.out;

import java.util.List;

public interface RolePermissionRepository {

    void replacePermissions(long tenantId, long roleId, List<Long> permissionIds, long expectedRoleVersion);

    List<Long> findActivePermissionIds(long tenantId, long roleId);

    /** Read-only view of the tenant's active permission catalog (DEF-174). */
    List<CatalogEntry> findCatalog(long tenantId);

    /** Read-only view of the permissions currently bound to a role (DEF-174). */
    List<CatalogEntry> findRolePermissions(long tenantId, long roleId);

    /** One active permission definition with its resource/operation metadata. */
    record CatalogEntry(
            long permissionId,
            String resourceCode,
            String resourceName,
            String operationCode,
            String operationName) {
    }
}
