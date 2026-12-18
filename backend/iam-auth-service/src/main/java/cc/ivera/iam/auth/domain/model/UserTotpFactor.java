package cc.ivera.iam.auth.domain.model;

import java.time.Instant;
import java.util.Objects;

public record UserTotpFactor(
        long id,
        long tenantId,
        long userId,
        String secretBase32,
        String status,
        long lastVerifiedStep,
        Instant enrolledAt,
        Instant verifiedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_DISABLED = "DISABLED";

    public UserTotpFactor {
        if (id <= 0 || tenantId <= 0 || userId <= 0) {
            throw new IllegalArgumentException("id, tenantId, and userId must be positive");
        }
        Objects.requireNonNull(secretBase32, "secretBase32 must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }

    public boolean isActive() {
        return STATUS_ACTIVE.equals(status);
    }
}
