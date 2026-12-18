package cc.ivera.iam.auth.domain.model;

import java.time.Instant;
import java.util.Objects;

public record ServiceApiKey(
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

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_REVOKED = "REVOKED";

    public ServiceApiKey {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("id and tenantId must be positive");
        }
        Objects.requireNonNull(keyName, "keyName must not be null");
        Objects.requireNonNull(keyPrefix, "keyPrefix must not be null");
        Objects.requireNonNull(keyHash, "keyHash must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }

    public boolean isActiveAt(Instant now) {
        return STATUS_ACTIVE.equals(status) && (expiresAt == null || now.isBefore(expiresAt));
    }
}
