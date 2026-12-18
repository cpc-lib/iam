package cc.ivera.iam.identity.interfaces.http.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Declarative full-sync request for {@code PUT /admin/v1/users/{userId}/assignments} (SPEC §2.2).
 */
public record ReplaceUserAssignmentsRequest(
        @NotNull Long version,
        @NotNull @Size(max = 50) List<@Valid UserAssignmentRequest> assignments) {
}
