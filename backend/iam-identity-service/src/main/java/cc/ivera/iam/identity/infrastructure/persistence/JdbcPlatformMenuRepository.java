package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.PlatformMenuRepository;
import cc.ivera.iam.identity.domain.model.MenuScope;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.PlatformGovernanceMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.PlatformMenuRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcPlatformMenuRepository implements PlatformMenuRepository {

    private final PlatformGovernanceMapper mapper;

    public JdbcPlatformMenuRepository(PlatformGovernanceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public List<PlatformMenu> findAll(MenuScope scope, String status) {
        String scopeStr = scope == null ? null : scope.name();
        String statusStr = (status == null || status.isBlank()) ? null : status.trim().toUpperCase();
        return mapper.selectPlatformMenus(scopeStr, statusStr).stream()
                .map(JdbcPlatformMenuRepository::toDomain)
                .toList();
    }

    @Override
    public Optional<PlatformMenu> findById(long id) {
        return Optional.ofNullable(mapper.selectPlatformMenuById(id))
                .map(JdbcPlatformMenuRepository::toDomain);
    }

    @Override
    public Optional<PlatformMenu> findByMenuKey(String menuKey) {
        return Optional.ofNullable(mapper.selectPlatformMenuByKey(menuKey))
                .map(JdbcPlatformMenuRepository::toDomain);
    }

    @Override
    public PlatformMenu save(PlatformMenu menu) {
        Instant now = menu.createdAt() == null ? Instant.now() : menu.createdAt();
        int inserted = mapper.insertPlatformMenu(
                menu.id(),
                menu.parentId(),
                menu.menuKey(),
                menu.menuType(),
                menu.menuScope().name(),
                menu.title(),
                menu.path(),
                menu.component(),
                menu.icon(),
                menu.sortOrder(),
                menu.permissionCode(),
                menu.permissionCodesJson(),
                menu.status(),
                menu.visible(),
                now);
        if (inserted != 1) {
            throw new IllegalStateException("platform menu insert did not affect exactly one row");
        }
        return menu;
    }

    @Override
    public void update(PlatformMenu menu, long expectedVersion) {
        int updated = mapper.updatePlatformMenu(
                menu.id(),
                menu.parentId(),
                menu.title(),
                menu.path(),
                menu.component(),
                menu.icon(),
                menu.sortOrder(),
                menu.permissionCode(),
                menu.permissionCodesJson(),
                menu.status(),
                menu.visible(),
                expectedVersion,
                menu.updatedAt() == null ? Instant.now() : menu.updatedAt());
        if (updated != 1) {
            throw new IllegalStateException("platform menu update conflict");
        }
    }

    private static PlatformMenu toDomain(PlatformMenuRow row) {
        return new PlatformMenu(
                row.id(),
                row.parentId(),
                row.menuKey(),
                row.menuType(),
                MenuScope.valueOf(row.menuScope()),
                row.title(),
                row.path(),
                row.component(),
                row.icon(),
                row.sortOrder(),
                row.permissionCode(),
                row.permissionCodesJson(),
                row.status(),
                row.visible(),
                row.version(),
                row.createdAt(),
                row.updatedAt());
    }
}
