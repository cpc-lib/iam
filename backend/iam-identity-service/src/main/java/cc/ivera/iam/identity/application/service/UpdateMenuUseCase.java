package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.identity.domain.model.Menu;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

public class UpdateMenuUseCase {

    private static final int MAX_MENU_DEPTH = 32;

    private final MenuRepository menuRepository;

    public UpdateMenuUseCase(MenuRepository menuRepository) {
        this.menuRepository = Objects.requireNonNull(menuRepository);
    }

    public Menu update(
            long tenantId,
            long menuId,
            Long parentId,
            String menuKey,
            String title,
            String path,
            String icon,
            int sortOrder,
            String permissionCode,
            String component,
            boolean visible,
            long expectedVersion) {
        Menu existing = menuRepository.findById(tenantId, menuId)
                .orElseThrow(() -> new IllegalArgumentException("menu not found"));

        if (existing.version() != expectedVersion) {
            throw new IllegalStateException("IAM_OPTIMISTIC_LOCK_ERROR: menu version mismatch");
        }

        if (parentId != null) {
            if (parentId == menuId) {
                throw new IllegalArgumentException("menu cannot be its own parent");
            }
            validateParentHierarchy(tenantId, menuId, parentId);
        }

        if (!existing.menuKey().equals(menuKey)) {
            menuRepository.findByKey(tenantId, menuKey).ifPresent(other -> {
                if (other.id() != menuId) {
                    throw new IllegalStateException("menu key already exists");
                }
            });
        }

        Menu updated = new Menu(
                menuId,
                tenantId,
                parentId,
                menuKey.trim(),
                title.trim(),
                path != null ? path.trim() : null,
                icon != null ? icon.trim() : null,
                sortOrder,
                existing.status(),
                existing.publishStatus(),
                permissionCode,
                component,
                visible,
                expectedVersion,
                existing.createdAt(),
                existing.updatedAt());

        boolean ok = menuRepository.update(updated, expectedVersion);
        if (!ok) {
            throw new IllegalStateException("failed to update menu");
        }

        return menuRepository.findById(tenantId, menuId)
                .orElseThrow(() -> new IllegalStateException("updated menu could not be reloaded"));
    }

    private void validateParentHierarchy(long tenantId, long menuId, long parentId) {
        Menu parent = menuRepository.findById(tenantId, parentId)
                .orElseThrow(() -> new IllegalArgumentException("parent menu not found"));
        Set<Long> visited = new HashSet<>();
        visited.add(menuId);
        Long cursor = parent.id();
        int hops = 0;
        while (cursor != null) {
            if (!visited.add(cursor)) {
                throw new IllegalArgumentException("circular reference detected in menu hierarchy");
            }
            if (++hops > MAX_MENU_DEPTH) {
                throw new IllegalArgumentException("menu hierarchy exceeds maximum depth of " + MAX_MENU_DEPTH);
            }
            Menu node = cursor.equals(parent.id())
                    ? parent
                    : menuRepository.findById(tenantId, cursor).orElse(null);
            cursor = (node != null) ? node.parentId() : null;
        }
    }
}
