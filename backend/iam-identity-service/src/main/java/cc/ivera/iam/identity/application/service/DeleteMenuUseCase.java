package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.identity.domain.model.Menu;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

public class DeleteMenuUseCase {

    private final MenuRepository menuRepository;

    public DeleteMenuUseCase(MenuRepository menuRepository) {
        this.menuRepository = Objects.requireNonNull(menuRepository);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long tenantId, long menuId, long expectedVersion) {
        Menu existing = menuRepository.findById(tenantId, menuId)
                .orElseThrow(() -> new IllegalArgumentException("menu not found"));

        if (existing.version() != expectedVersion) {
            throw new IllegalStateException("IAM_OPTIMISTIC_LOCK_ERROR: menu version mismatch");
        }

        if (menuRepository.countChildren(tenantId, menuId) > 0) {
            throw new IllegalStateException("cannot delete menu with child menus");
        }

        boolean ok = menuRepository.delete(tenantId, menuId, expectedVersion);
        if (!ok) {
            throw new IllegalStateException("failed to delete menu");
        }
        menuRepository.deleteRoleMenusByMenuId(tenantId, menuId);
    }
}
