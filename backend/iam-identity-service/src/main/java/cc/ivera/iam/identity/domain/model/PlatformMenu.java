package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Authoritative platform master menu catalog entry (SPEC 48 §16.3.1).
 */
public record PlatformMenu(
        long id,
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
        String status,
        boolean visible,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public PlatformMenu {
        if (id <= 0) {
            throw new IllegalArgumentException("platformMenu id must be positive");
        }
        Objects.requireNonNull(menuKey, "menuKey must not be null");
        Objects.requireNonNull(menuType, "menuType must not be null");
        Objects.requireNonNull(menuScope, "menuScope must not be null");
        Objects.requireNonNull(title, "title must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }
}
