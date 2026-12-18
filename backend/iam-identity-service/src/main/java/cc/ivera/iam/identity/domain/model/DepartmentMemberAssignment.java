package cc.ivera.iam.identity.domain.model;

import java.util.Objects;

/**
 * Projection combining a {@link User} with a specific active {@link UserDepartmentAssignment}
 * inside a queried department (SPEC §3.5).
 */
public record DepartmentMemberAssignment(
        User user,
        UserDepartmentAssignment assignment) {

    public DepartmentMemberAssignment {
        Objects.requireNonNull(user, "user must not be null");
        Objects.requireNonNull(assignment, "assignment must not be null");
    }
}
