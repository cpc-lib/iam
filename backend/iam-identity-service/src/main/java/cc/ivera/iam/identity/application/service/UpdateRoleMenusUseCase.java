package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.Role;

import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class UpdateRoleMenusUseCase {

    private final RoleRepository roleRepository;
    private final TenantMenuEntitlementRepository entitlementRepository;
    private final long rootTenantId;

    public UpdateRoleMenusUseCase(RoleRepository roleRepository) {
        this(roleRepository, null, 0L);
    }

    public UpdateRoleMenusUseCase(
            RoleRepository roleRepository,
            TenantMenuEntitlementRepository entitlementRepository,
            long rootTenantId) {
        this.roleRepository = Objects.requireNonNull(roleRepository);
        this.entitlementRepository = entitlementRepository;
        this.rootTenantId = rootTenantId;
    }

    public void updateRoleMenus(long callerTenantId, long roleId, List<Long> menuIds) {
        Role role = roleRepository.findById(callerTenantId, roleId)
                .orElseGet(() -> {
                    Long rTenant = roleRepository.findTenantIdByRoleId(roleId);
                    if (rTenant != null && rTenant > 0) {
                        return roleRepository.findById(rTenant, roleId).orElse(null);
                    }
                    return null;
                });
        if (role == null) {
            throw new IllegalArgumentException("角色不存在 (ID: " + roleId + ")");
        }
        if (role.tenantId() != callerTenantId) {
            throw new SecurityException("无权修改非本租户创建角色的菜单权限 (所属租户: " + role.tenantId() + ")");
        }

        // SPEC 48 §16.5.3: Enforce tenant menu entitlement ceiling on non-root tenants.
        if (entitlementRepository != null
                && (rootTenantId <= 0 || role.tenantId() != rootTenantId)
                && menuIds != null && !menuIds.isEmpty()) {
            boolean enforced = entitlementRepository.findTenantMeta(role.tenantId())
                    .map(meta -> meta.entitlementVersion() > 0)
                    .orElse(false);
            Set<Long> allowedMenuIds = entitlementRepository.findEntitledTenantMenuIds(role.tenantId());
            if (enforced || !allowedMenuIds.isEmpty()) {
                for (Long requestedMenuId : menuIds) {
                    if (requestedMenuId == null || !allowedMenuIds.contains(requestedMenuId)) {
                        throw PlatformGovernanceException.tenantMenuExceedsEntitlement(
                                "菜单 ID " + requestedMenuId + " 超出当前租户的平台菜单授权边界");
                    }
                }
            }
        }

        roleRepository.replaceRoleMenus(role.tenantId(), roleId, menuIds);
    }
}
