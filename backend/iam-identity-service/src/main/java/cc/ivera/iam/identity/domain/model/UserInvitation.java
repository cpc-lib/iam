package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * DEF-173 ④: One-time hashed user invitation token record for {@code UserStatus.INVITED} activation.
 */
public record UserInvitation(
        long id,
        long tenantId,
        long userId,
        String tokenHash,
        String status,
        Instant expiresAt,
        Instant acceptedAt,
        long createdBy,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ACCEPTED = "ACCEPTED";
    public static final String STATUS_REVOKED = "REVOKED";

    public UserInvitation {
        if (id <= 0 || tenantId <= 0 || userId <= 0) {
            throw new IllegalArgumentException("id, tenantId, and userId must be positive");
        }
        Objects.requireNonNull(tokenHash, "tokenHash must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    }

    public boolean isPending() {
        return STATUS_PENDING.equals(status);
    }
}
