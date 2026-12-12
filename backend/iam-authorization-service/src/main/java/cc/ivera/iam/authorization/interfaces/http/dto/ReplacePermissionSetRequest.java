package cc.ivera.iam.authorization.interfaces.http.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ReplacePermissionSetRequest(
        @NotNull Long version,
        @NotNull @Size(max = 1000) List<@NotNull @Positive Long> permissionIds) {
}
