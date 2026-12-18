package cc.ivera.iam.organization.infrastructure.persistence.row;

import java.time.Instant;

public record PositionRow(
        long id,
        long tenantId,
        String positionCode,
        String positionName,
        Long organizationId,
        int sortOrder,
        String description,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
