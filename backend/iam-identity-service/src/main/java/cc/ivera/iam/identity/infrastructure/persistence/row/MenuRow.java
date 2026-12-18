package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record MenuRow(
        long id,
        long tenantId,
        Long parentId,
        String menuKey,
        String title,
        String path,
        String icon,
        int sortOrder,
        String status,
        String publishStatus,
        String permissionCode,
        String component,
        boolean visible,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
