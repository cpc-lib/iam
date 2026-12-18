package cc.ivera.iam.identity.application.command;

import cc.ivera.iam.identity.domain.model.IdentityType;

import java.util.List;
import java.util.Objects;

public record CreateUserCommand(
        long tenantId,
        String displayName,
        IdentityType identityType,
        String identityValue,
        String initialPassword,
        Long departmentId,
        Long positionId,
        List<UserAssignmentInput> assignments,
        String email,
        String phone,
        String requestId,
        Long operatorId) {

    public CreateUserCommand(
            long tenantId,
            String displayName,
            IdentityType identityType,
            String identityValue,
            String initialPassword,
            Long departmentId,
            Long positionId,
            String email,
            String phone,
            String requestId,
            Long operatorId) {
        this(tenantId, displayName, identityType, identityValue, initialPassword,
                departmentId, positionId, null, email, phone, requestId, operatorId);
    }

    public CreateUserCommand(
            long tenantId,
            String displayName,
            IdentityType identityType,
            String identityValue,
            String initialPassword,
            String requestId) {
        this(tenantId, displayName, identityType, identityValue, initialPassword,
                null, null, null, null, null, requestId, null);
    }

    public CreateUserCommand {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        Objects.requireNonNull(displayName, "displayName must not be null");
        Objects.requireNonNull(identityType, "identityType must not be null");
        Objects.requireNonNull(identityValue, "identityValue must not be null");
        Objects.requireNonNull(requestId, "requestId must not be null");
        assignments = assignments == null ? null : List.copyOf(assignments);
    }
}
