package cc.ivera.iam.organization.infrastructure.persistence.row;

import java.time.Instant;

public record OrganizationRow(
        long id,
        long tenantId,
        String orgCode,
        String orgName,
        Long parentId,
        Long leaderUserId,
        String materializedPath,
        int depth,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
