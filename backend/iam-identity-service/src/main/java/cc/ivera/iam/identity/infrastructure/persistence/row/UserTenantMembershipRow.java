package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record UserTenantMembershipRow(
        long id,
        long personId,
        long tenantId,
        long userId,
        String membershipRole,
        String status,
        boolean isDefault,
        Instant createdAt,
        Instant updatedAt) {
}
