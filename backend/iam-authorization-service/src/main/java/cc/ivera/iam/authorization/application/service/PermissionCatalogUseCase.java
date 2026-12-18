package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.RolePermissionRepository;

import java.util.List;
import java.util.Objects;

/**
 * Read-only views over the tenant permission catalog and role-permission bindings
 * (DEF-174). Administrators previously had no way to see which permissions exist or
 * what a role actually holds before calling the blind full-replacement API.
 */
public class PermissionCatalogUseCase {

    private final RolePermissionRepository rolePermissionRepository;

    public PermissionCatalogUseCase(RolePermissionRepository rolePermissionRepository) {
        this.rolePermissionRepository = Objects.requireNonNull(rolePermissionRepository);
    }

    public List<RolePermissionRepository.CatalogEntry> catalog(long tenantId) {
        requireTenant(tenantId);
        return rolePermissionRepository.findCatalog(tenantId);
    }

    public List<RolePermissionRepository.CatalogEntry> rolePermissions(long tenantId, long roleId) {
        requireTenant(tenantId);
        if (roleId <= 0) {
            throw new IllegalArgumentException("roleId must be positive");
        }
        return rolePermissionRepository.findRolePermissions(tenantId, roleId);
    }

    private static void requireTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
    }
}
