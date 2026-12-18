package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record RevocableSessionRow(
        long sessionId,
        long userId,
        Instant idleExpireAt,
        Instant absoluteExpireAt,
        long sessionVersion,
        long tokenVersion) {
}
