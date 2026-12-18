package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record TenantQuotaRow(
        long tenantId,
        int maxUsers,
        int maxRoles,
        long maxStorageBytes,
        int rateLimitRps,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
