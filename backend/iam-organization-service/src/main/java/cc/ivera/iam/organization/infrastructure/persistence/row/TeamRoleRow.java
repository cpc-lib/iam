package cc.ivera.iam.organization.infrastructure.persistence.row;

import java.time.Instant;

public record TeamRoleRow(
        long id,
        long tenantId,
        long teamId,
        String roleCode,
        String roleName,
        String description,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
