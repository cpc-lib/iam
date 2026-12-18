package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * DEF-172 ③: Tenant Offboarding lifecycle job (COOLING_DOWN -> ERASED / CANCELLED).
 */
public record TenantOffboardingJob(
        long id,
        long tenantId,
        String status,
        String reason,
        int coolingDays,
        Instant coolingEndsAt,
        String exportSnapshotJson,
        long requestedBy,
        Long erasedBy,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static final String STATUS_COOLING_DOWN = "COOLING_DOWN";
    public static final String STATUS_ERASED = "ERASED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    public TenantOffboardingJob {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("id and tenantId must be positive");
        }
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(reason, "reason must not be null");
        if (coolingDays < 0 || coolingDays > 90) {
            throw new IllegalArgumentException("coolingDays must be between 0 and 90");
        }
        Objects.requireNonNull(coolingEndsAt, "coolingEndsAt must not be null");
    }

    public boolean isCoolingDown() {
        return STATUS_COOLING_DOWN.equals(status);
    }

    public boolean isErased() {
        return STATUS_ERASED.equals(status);
    }
}
