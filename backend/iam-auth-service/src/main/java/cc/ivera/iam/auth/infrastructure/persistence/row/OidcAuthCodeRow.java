package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record OidcAuthCodeRow(
        long id,
        long tenantId,
        String codeHash,
        String clientId,
        long userId,
        String redirectUri,
        String scope,
        String codeChallenge,
        String codeChallengeMethod,
        Instant expiresAt,
        Instant consumedAt,
        Instant createdAt) {
}
