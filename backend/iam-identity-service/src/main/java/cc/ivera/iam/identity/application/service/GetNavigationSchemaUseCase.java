package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.Menu;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.TenantMenuEntitlement;
import cc.ivera.iam.identity.domain.model.UserRole;
import cc.ivera.iam.identity.domain.model.navigation.NavItem;
import cc.ivera.iam.identity.domain.model.navigation.NavSchemaNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public class GetNavigationSchemaUseCase {

    private final MenuRepository menuRepository;
    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final TenantMenuEntitlementRepository entitlementRepository;
    private final long rootTenantId;

    public GetNavigationSchemaUseCase() {
        this(null, null, null, null, 0L);
    }

    public GetNavigationSchemaUseCase(MenuRepository menuRepository) {
        this(menuRepository, null, null, null, 0L);
    }

    public GetNavigationSchemaUseCase(
            MenuRepository menuRepository,
            UserRoleRepository userRoleRepository,
            RoleRepository roleRepository) {
        this(menuRepository, userRoleRepository, roleRepository, null, 0L);
    }

    public GetNavigationSchemaUseCase(
            MenuRepository menuRepository,
            UserRoleRepository userRoleRepository,
            RoleRepository roleRepository,
            TenantMenuEntitlementRepository entitlementRepository,
            long rootTenantId) {
        this.menuRepository = menuRepository;
        this.userRoleRepository = userRoleRepository;
        this.roleRepository = roleRepository;
        this.entitlementRepository = entitlementRepository;
        this.rootTenantId = rootTenantId;
    }

    public List<NavSchemaNode> getSchema(long tenantId, Long userId) {
        if (menuRepository == null) {
            return List.of();
        }

        boolean isRootTenant = rootTenantId > 0 && tenantId == rootTenantId;
        List<TenantMenuEntitlement> entitlements = (!isRootTenant && entitlementRepository != null)
                ? entitlementRepository.findByTenantId(tenantId)
                : List.of();
        boolean entitlementEnforced = !isRootTenant && entitlementRepository != null
                && (entitlements != null && !entitlements.isEmpty()
                    || entitlementRepository.findTenantMeta(tenantId)
                            .map(meta -> meta.entitlementVersion() > 0)
                            .orElse(false));

        List<Menu> menus;
        if (userId != null) {
            // 平台根租户的超级管理员无菜单裁剪限制
            if (isSuperAdmin(tenantId, userId) && (rootTenantId <= 0 || isRootTenant)) {
                menus = menuRepository.findPublishedActive(tenantId);
            } else {
                // 纯数据库数据控制：根据用户角色和关联的角色-菜单表查询其授权的活动菜单
                menus = menuRepository.findPublishedActiveByUser(tenantId, userId);
                // SPEC 48 §16.5.3: 当租户已启用平台菜单授权边界时，彻底移除 TENANT_ADMIN 兜底回退（Fail-Closed）
                if (!entitlementEnforced && (menus == null || menus.isEmpty()) && isAdminUser(tenantId, userId)) {
                    menus = menuRepository.findPublishedActive(tenantId);
                }
            }
        } else {
            menus = menuRepository.findPublishedActive(tenantId);
        }

        if (entitlementEnforced && menus != null && !menus.isEmpty()) {
            Set<String> entitledKeys = entitlements == null
                    ? Set.of()
                    : entitlements.stream().map(TenantMenuEntitlement::menuKey).collect(Collectors.toSet());
            menus = menus.stream()
                    .filter(m -> entitledKeys.contains(m.menuKey()))
                    .toList();
        }

        if (menus == null || menus.isEmpty()) {
            return List.of();
        }

        return buildNodesFromMenus(menus, tenantId);
    }

    private boolean isSuperAdmin(long tenantId, long userId) {
        return hasAnyRoleCode(tenantId, userId, "SUPER_ADMIN");
    }

    private boolean isAdminUser(long tenantId, long userId) {
        return hasAnyRoleCode(tenantId, userId, "SUPER_ADMIN", "TENANT_ADMIN");
    }

    private boolean hasAnyRoleCode(long tenantId, long userId, String... targetCodes) {
        if (roleRepository == null) {
            return false;
        }
        // Single joined query eliminates N+1 roleRepository.findById calls (DEF-088).
        List<Role> roles = roleRepository.findRolesByUserId(tenantId, userId);
        if (roles != null && !roles.isEmpty()) {
            for (Role role : roles) {
                for (String target : targetCodes) {
                    if (target.equalsIgnoreCase(role.roleCode())) {
                        return true;
                    }
                }
            }
            return false;
        }
        if (userRoleRepository == null) {
            return false;
        }
        List<UserRole> activeRoles = userRoleRepository.findActiveByUser(tenantId, userId);
        if (activeRoles == null || activeRoles.isEmpty()) {
            return false;
        }
        for (UserRole ur : activeRoles) {
            Optional<Role> roleOpt = roleRepository.findById(tenantId, ur.roleId());
            if (roleOpt.isPresent()) {
                String code = roleOpt.get().roleCode();
                for (String target : targetCodes) {
                    if (target.equalsIgnoreCase(code)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private List<NavSchemaNode> buildNodesFromMenus(List<Menu> menus, long tenantId) {
        // 自动补全子项所依赖的父级目录节点，杜绝因仅勾选子菜单导致目录在侧边栏丢失
        List<Menu> allPublished = menuRepository.findPublishedActive(tenantId);
        Map<Long, Menu> allMap = allPublished.stream()
                .collect(Collectors.toMap(Menu::id, m -> m, (a, b) -> a));

        Map<Long, Menu> effectiveMenus = new LinkedHashMap<>();
        for (Menu m : menus) {
            effectiveMenus.put(m.id(), m);
            Long pid = m.parentId();
            while (pid != null && !effectiveMenus.containsKey(pid)) {
                Menu parent = allMap.get(pid);
                if (parent != null) {
                    effectiveMenus.put(parent.id(), parent);
                    pid = parent.parentId();
                } else {
                    break;
                }
            }
        }

        Map<Long, List<Menu>> childrenByParent = new LinkedHashMap<>();
        List<Menu> rootMenus = new ArrayList<>();

        for (Menu m : effectiveMenus.values()) {
            if (m.parentId() == null) {
                rootMenus.add(m);
            } else {
                childrenByParent.computeIfAbsent(m.parentId(), k -> new ArrayList<>()).add(m);
            }
        }

        List<NavSchemaNode> nodes = new ArrayList<>();
        int orderIndex = 1;
        for (Menu root : rootMenus) {
            List<Menu> children = childrenByParent.get(root.id());
            List<NavItem> items = null;
            if (children != null && !children.isEmpty()) {
                items = children.stream()
                        .map(c -> new NavItem(c.menuKey(), c.path(), c.title(), c.icon(), c.sortOrder()))
                        .toList();
            }
            nodes.add(new NavSchemaNode(
                    root.menuKey(),
                    root.title(),
                    root.path(),
                    root.icon(),
                    root.sortOrder() > 0 ? root.sortOrder() : orderIndex++,
                    items));
        }
        return nodes;
    }
}
