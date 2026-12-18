package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Tenant-level menu entitlement boundary record (SPEC 48 §16.3.1).
 */
public record TenantMenuEntitlement(
        long id,
        long tenantId,
        long platformMenuId,
        String menuKey,
        String sourceType,
        long grantedBy,
        Instant grantedAt,
        long version) {

    public TenantMenuEntitlement {
        if (id <= 0 || tenantId <= 0 || platformMenuId <= 0 || grantedBy <= 0) {
            throw new IllegalArgumentException("ids must be positive");
        }
        Objects.requireNonNull(menuKey, "menuKey must not be null");
        Objects.requireNonNull(sourceType, "sourceType must not be null");
        Objects.requireNonNull(grantedAt, "grantedAt must not be null");
    }
}
