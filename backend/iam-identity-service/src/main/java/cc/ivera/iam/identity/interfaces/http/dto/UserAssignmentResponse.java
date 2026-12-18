package cc.ivera.iam.identity.interfaces.http.dto;

import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;

import java.time.Instant;

/**
 * Response DTO for one user department-position assignment.
 * All 64-bit business IDs serialize as decimal strings via {@code iam-common-web};
 * {@code version} uses {@link NumericLong}.
 */
public record UserAssignmentResponse(
        long id,
        long userId,
        long departmentId,
        Long positionId,
        String assignmentType,
        boolean isPrimary,
        Long reportingManagerId,
        int sortOrder,
        String status,
        Instant effectiveFrom,
        Instant effectiveTo,
        @NumericLong long version,
        Instant createdAt,
        Instant updatedAt) {

    public static UserAssignmentResponse from(UserDepartmentAssignment assignment) {
        if (assignment == null) {
            return null;
        }
        return new UserAssignmentResponse(
                assignment.id(),
                assignment.userId(),
                assignment.departmentId(),
                assignment.positionId(),
                assignment.assignmentType().name(),
                assignment.primary(),
                assignment.reportingManagerId(),
                assignment.sortOrder(),
                assignment.status().name(),
                assignment.effectiveFrom(),
                assignment.effectiveTo(),
                assignment.version(),
                assignment.createdAt(),
                assignment.updatedAt());
    }
}
