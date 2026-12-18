package cc.ivera.iam.identity.domain.model;

import java.time.Instant;

/**
 * Links a global natural person to a specific tenant user account (DEF-173 ①).
 */
public record UserTenantMembership(
        long id,
        long personId,
        long tenantId,
        long userId,
        String membershipRole,
        String status,
        boolean isDefault,
        Instant createdAt,
        Instant updatedAt) {

    public UserTenantMembership {
        if (id <= 0 || personId <= 0 || tenantId <= 0 || userId <= 0) {
            throw new IllegalArgumentException("membership identifiers must be positive");
        }
        membershipRole = (membershipRole == null || membershipRole.isBlank())
                ? "MEMBER"
                : membershipRole.trim().toUpperCase();
        status = (status == null || status.isBlank()) ? "ACTIVE" : status.trim().toUpperCase();
    }
}
