package cc.ivera.iam.auth.domain.model;

import java.time.Instant;

/**
 * Short-lived single-use OAuth2 authorization code record (DEF-169 Phase 2).
 */
public record OidcAuthorizationCode(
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

    public boolean isConsumableAt(Instant now) {
        return consumedAt == null && expiresAt != null && expiresAt.isAfter(now);
    }
}
