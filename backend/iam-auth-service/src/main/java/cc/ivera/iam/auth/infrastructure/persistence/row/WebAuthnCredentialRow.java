package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record WebAuthnCredentialRow(
        long id,
        long tenantId,
        long userId,
        String credentialId,
        String publicKeyCose,
        long signCount,
        String aaguid,
        String transports,
        String deviceName,
        String status,
        Instant createdAt,
        Instant lastUsedAt) {
}
