package cc.ivera.iam.identity.interfaces.http.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateUserRequest(
        @NotBlank @Size(max = 128) String displayName,
        @Size(max = 320) String email,
        @Size(max = 32) String phone,
        Long departmentId,
        Long positionId,
        @Size(max = 50) List<@Valid UserAssignmentRequest> assignments,
        @NotNull Long version) {

    public UpdateUserRequest(
            String displayName,
            String email,
            String phone,
            Long departmentId,
            Long positionId,
            Long version) {
        this(displayName, email, phone, departmentId, positionId, null, version);
    }
}
