package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record TenantMenuEntitlementRow(
        long id,
        long tenantId,
        long platformMenuId,
        String menuKey,
        String sourceType,
        long grantedBy,
        Instant grantedAt,
        long version) {
}
