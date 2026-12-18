package cc.ivera.iam.identity.interfaces.http.dto;

import cc.ivera.iam.identity.domain.model.IdentityType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateUserRequest(
        @NotBlank @Size(max = 128) String displayName,
        @NotNull Identity identity,
        @Size(min = 15, max = 128) String initialPassword,
        Long departmentId,
        Long positionId,
        @Size(max = 50) List<@Valid UserAssignmentRequest> assignments,
        String email,
        String phone) {

    public CreateUserRequest(
            String displayName,
            Identity identity,
            String initialPassword,
            Long departmentId,
            Long positionId,
            String email,
            String phone) {
        this(displayName, identity, initialPassword, departmentId, positionId, null, email, phone);
    }

    public CreateUserRequest(
            String displayName,
            Identity identity,
            String initialPassword) {
        this(displayName, identity, initialPassword, null, null, null, null, null);
    }

    public record Identity(
            @NotNull IdentityType type,
            @NotBlank @Size(max = 320) String value) {
    }
}
