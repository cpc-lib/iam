package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record PlatformMenuRow(
        long id,
        Long parentId,
        String menuKey,
        String menuType,
        String menuScope,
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
}
