package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record UserTotpFactorRow(
        long id,
        long tenantId,
        long userId,
        String secretBase32,
        String status,
        long lastVerifiedStep,
        Instant enrolledAt,
        Instant verifiedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
