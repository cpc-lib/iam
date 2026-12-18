package cc.ivera.iam.identity.domain.model;

import java.time.Instant;

/**
 * DEF-172: Tenant hard resource quotas enforced at write time.
 */
public record TenantQuota(
        long tenantId,
        int maxUsers,
        int maxRoles,
        long maxStorageBytes,
        int rateLimitRps,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public TenantQuota {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (maxUsers < 1 || maxUsers > 1_000_000) {
            throw new IllegalArgumentException("maxUsers must be between 1 and 1000000");
        }
        if (maxRoles < 1 || maxRoles > 100_000) {
            throw new IllegalArgumentException("maxRoles must be between 1 and 100000");
        }
        if (maxStorageBytes < 1048576L) {
            throw new IllegalArgumentException("maxStorageBytes must be at least 1 MiB");
        }
        if (rateLimitRps < 1 || rateLimitRps > 100_000) {
            throw new IllegalArgumentException("rateLimitRps must be between 1 and 100000");
        }
    }

    public static TenantQuota defaultFor(long tenantId, Instant now) {
        return new TenantQuota(tenantId, 500, 100, 10_737_418_240L, 100, 0L, now, now);
    }
}
