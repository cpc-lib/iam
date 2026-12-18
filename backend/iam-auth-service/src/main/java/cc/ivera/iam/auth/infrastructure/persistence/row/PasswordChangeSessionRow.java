package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record PasswordChangeSessionRow(
        long sessionId,
        Instant idleExpireAt,
        Instant absoluteExpireAt,
        long sessionVersion) {
}
