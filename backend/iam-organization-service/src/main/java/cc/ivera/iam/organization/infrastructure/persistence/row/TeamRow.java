package cc.ivera.iam.organization.infrastructure.persistence.row;

import java.time.Instant;

public record TeamRow(
        long id,
        long tenantId,
        long organizationId,
        Long parentTeamId,
        String teamCode,
        String teamName,
        String materializedPath,
        int depth,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
