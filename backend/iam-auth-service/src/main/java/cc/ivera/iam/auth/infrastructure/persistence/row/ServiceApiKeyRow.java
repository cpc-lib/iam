package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record ServiceApiKeyRow(
        long id,
        long tenantId,
        String keyName,
        String keyPrefix,
        String keyHash,
        String scopesJson,
        String status,
        Instant expiresAt,
        Instant lastUsedAt,
        long createdBy,
        Long revokedBy,
        Instant revokedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
