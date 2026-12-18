package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.PlatformMenuRepository;
import cc.ivera.iam.identity.domain.model.MenuScope;
import cc.ivera.iam.identity.domain.model.PlatformMenu;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Manages the authoritative platform master menu catalog (SPEC 48 §16.4.3).
 */
public class ManagePlatformMenuCatalogUseCase {

    private final PlatformMenuRepository platformMenuRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public ManagePlatformMenuCatalogUseCase(
            PlatformMenuRepository platformMenuRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.platformMenuRepository = Objects.requireNonNull(platformMenuRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    public List<PlatformMenu> list(MenuScope scope, String status) {
        return platformMenuRepository.findAll(scope, status);
    }

    public PlatformMenu create(CreatePlatformMenuCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        String menuKey = requireText(command.menuKey(), "menuKey", 64);
        String title = requireText(command.title(), "title", 128);
        String menuType = normalizeMenuType(command.menuType());
        MenuScope scope = Objects.requireNonNull(command.menuScope(), "menuScope must not be null");

        if (platformMenuRepository.findByMenuKey(menuKey).isPresent()) {
            throw new IllegalStateException("platform menu key already exists: " + menuKey);
        }
        if (command.parentId() != null) {
            platformMenuRepository.findById(command.parentId())
                    .orElseThrow(() -> new IllegalArgumentException("parent platform menu not found: " + command.parentId()));
        }

        Instant now = clock.instant();
        PlatformMenu menu = new PlatformMenu(
                idGenerator.nextId(),
                command.parentId(),
                menuKey,
                menuType,
                scope,
                title,
                trimToNull(command.path()),
                trimToNull(command.component()),
                trimToNull(command.icon()),
                command.sortOrder(),
                trimToNull(command.permissionCode()),
                trimToNull(command.permissionCodesJson()),
                "ACTIVE",
                command.visible(),
                0L,
                now,
                now);
        return platformMenuRepository.save(menu);
    }

    private static String normalizeMenuType(String raw) {
        String val = raw == null ? "MENU" : raw.trim().toUpperCase();
        if (!val.equals("DIRECTORY") && !val.equals("MENU") && !val.equals("BUTTON")) {
            throw new IllegalArgumentException("menuType must be DIRECTORY, MENU, or BUTTON");
        }
        return val;
    }

    private static String requireText(String raw, String field, int maxLength) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException(field + " exceeds maximum length " + maxLength);
        }
        return trimmed;
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record CreatePlatformMenuCommand(
            Long parentId,
            String menuKey,
            String menuType,
            MenuScope menuScope,
            String title,
            String path,
            String component,
            String icon,
            int sortOrder,
            String permissionCode,
            String permissionCodesJson,
            boolean visible) {
    }
}
