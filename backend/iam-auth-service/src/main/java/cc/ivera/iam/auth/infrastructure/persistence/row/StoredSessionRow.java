package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record StoredSessionRow(
        long userId,
        String status,
        Instant idleExpireAt,
        Instant absoluteExpireAt,
        long sessionVersion) {
}
