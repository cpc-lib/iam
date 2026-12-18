package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable domain entity representing one user-department-position assignment (SPEC §2.2).
 */
public record UserDepartmentAssignment(
        long id,
        long tenantId,
        long userId,
        long departmentId,
        Long positionId,
        AssignmentType assignmentType,
        boolean primary,
        Long reportingManagerId,
        int sortOrder,
        AssignmentStatus status,
        Instant effectiveFrom,
        Instant effectiveTo,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public UserDepartmentAssignment {
        if (id <= 0 || tenantId <= 0 || userId <= 0 || departmentId <= 0) {
            throw new IllegalArgumentException("id, tenantId, userId and departmentId must be positive");
        }
        if (positionId != null && positionId <= 0) {
            throw new IllegalArgumentException("positionId must be positive when present");
        }
        if (reportingManagerId != null && reportingManagerId <= 0) {
            throw new IllegalArgumentException("reportingManagerId must be positive when present");
        }
        Objects.requireNonNull(assignmentType, "assignmentType must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(effectiveFrom, "effectiveFrom must not be null");
        if (primary != (assignmentType == AssignmentType.PRIMARY)) {
            throw new IllegalArgumentException("primary flag must match assignmentType == PRIMARY");
        }
        if (assignmentType == AssignmentType.TEMPORARY && effectiveTo == null) {
            throw new IllegalArgumentException("TEMPORARY assignment requires effectiveTo");
        }
        if (effectiveTo != null && !effectiveTo.isAfter(effectiveFrom)) {
            throw new IllegalArgumentException("effectiveTo must be strictly after effectiveFrom");
        }
    }

    /**
     * Runtime Fail-Closed effective window check (SPEC §2.2 invariant #3).
     */
    public boolean isEffectiveAt(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return status == AssignmentStatus.ACTIVE
                && !effectiveFrom.isAfter(now)
                && (effectiveTo == null || effectiveTo.isAfter(now));
    }

    /**
     * Normalized position key matching DB generated column {@code IFNULL(position_id, 0)}.
     */
    public long positionKey() {
        return positionId == null ? 0L : positionId;
    }
}
