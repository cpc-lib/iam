package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

/**
 * Persistence row mapping {@code iam_user_department}.
 */
public record UserDepartmentRow(
        long id,
        long tenantId,
        long userId,
        long departmentId,
        Long positionId,
        String assignmentType,
        boolean primary,
        Long reportingManagerId,
        int sortOrder,
        String status,
        Instant effectiveFrom,
        Instant effectiveTo,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
