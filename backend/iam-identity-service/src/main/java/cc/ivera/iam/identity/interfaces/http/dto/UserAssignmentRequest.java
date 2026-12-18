package cc.ivera.iam.identity.interfaces.http.dto;

import cc.ivera.iam.identity.domain.model.AssignmentType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.Instant;

/**
 * Request item for creating or replacing a user department-position assignment (SPEC §2.2).
 */
public record UserAssignmentRequest(
        @NotNull @Positive Long departmentId,
        @Positive Long positionId,
        AssignmentType assignmentType,
        @Positive Long reportingManagerId,
        Integer sortOrder,
        Instant effectiveFrom,
        Instant effectiveTo) {

    public UserAssignmentRequest(Long departmentId, Long positionId, AssignmentType assignmentType) {
        this(departmentId, positionId, assignmentType, null, 0, null, null);
    }
}
