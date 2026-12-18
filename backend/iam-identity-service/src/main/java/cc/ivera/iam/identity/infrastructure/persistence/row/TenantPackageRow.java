package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record TenantPackageRow(
        long id,
        String packageCode,
        String packageName,
        String description,
        int defaultMaxUsers,
        long defaultMaxStorageBytes,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
