package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record WebAuthnChallengeRow(
        String challengeId,
        long tenantId,
        Long userId,
        String username,
        String ceremonyType,
        String challengeB64,
        String rpId,
        String status,
        Instant expiresAt,
        Instant createdAt) {
}
