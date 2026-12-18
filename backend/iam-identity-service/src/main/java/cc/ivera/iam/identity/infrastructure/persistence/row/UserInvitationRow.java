package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record UserInvitationRow(
        long id,
        long tenantId,
        long userId,
        String tokenHash,
        String status,
        Instant expiresAt,
        Instant acceptedAt,
        long createdBy,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
