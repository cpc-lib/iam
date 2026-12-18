package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record ActiveSessionRow(
        long id,
        long tenantId,
        long sessionId,
        long userId,
        String status,
        String deviceType,
        Instant lastAccessAt,
        Instant idleExpireAt,
        Instant absoluteExpireAt,
        Instant lastStrongAuthAt,
        Instant revokedAt,
        String revokeReason,
        long sessionVersion,
        Instant createdAt,
        Instant updatedAt) {
}
