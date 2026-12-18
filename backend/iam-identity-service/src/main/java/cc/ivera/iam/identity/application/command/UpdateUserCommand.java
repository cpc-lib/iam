package cc.ivera.iam.identity.application.command;

import java.util.List;
import java.util.Objects;

public record UpdateUserCommand(
        long tenantId,
        long userId,
        String displayName,
        String email,
        String phone,
        Long departmentId,
        Long positionId,
        List<UserAssignmentInput> assignments,
        long expectedVersion,
        String requestId,
        Long operatorId) {

    public UpdateUserCommand(
            long tenantId,
            long userId,
            String displayName,
            String email,
            String phone,
            Long departmentId,
            Long positionId,
            long expectedVersion,
            String requestId) {
        this(tenantId, userId, displayName, email, phone, departmentId, positionId, null, expectedVersion, requestId, null);
    }

    public UpdateUserCommand {
        if (tenantId <= 0 || userId <= 0) {
            throw new IllegalArgumentException("tenantId and userId must be positive");
        }
        Objects.requireNonNull(displayName, "displayName must not be null");
        Objects.requireNonNull(requestId, "requestId must not be null");
        assignments = assignments == null ? null : List.copyOf(assignments);
    }
}
