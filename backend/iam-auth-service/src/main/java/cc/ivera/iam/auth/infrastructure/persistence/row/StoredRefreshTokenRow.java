package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record StoredRefreshTokenRow(
        long id,
        long tenantId,
        long userId,
        long sessionId,
        long tokenFamilyId,
        String status,
        Instant expireAt) {
}
