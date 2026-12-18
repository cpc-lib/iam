package cc.ivera.iam.sharing.infrastructure.persistence.row;

import java.time.Instant;

public record GuestShareLinkRow(
        long id,
        long tenantId,
        String resourceType,
        long resourceId,
        String resourceName,
        long createdBy,
        String tokenHash,
        String passcodeHash,
        int maxAccessCount,
        int accessCount,
        boolean watermarkEnforced,
        String status,
        Instant expiresAt,
        Instant revokedAt,
        Instant createdAt,
        Instant updatedAt) {
}
