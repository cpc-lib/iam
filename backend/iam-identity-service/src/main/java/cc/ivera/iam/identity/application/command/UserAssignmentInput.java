package cc.ivera.iam.identity.application.command;

import cc.ivera.iam.identity.domain.model.AssignmentType;

import java.time.Instant;

/**
 * Inbound command item describing one user department-position assignment (SPEC §2.2).
 */
public record UserAssignmentInput(
        long departmentId,
        Long positionId,
        AssignmentType assignmentType,
        Long reportingManagerId,
        Integer sortOrder,
        Instant effectiveFrom,
        Instant effectiveTo) {

    public UserAssignmentInput(long departmentId, Long positionId, AssignmentType assignmentType) {
        this(departmentId, positionId, assignmentType, null, 0, null, null);
    }
}
