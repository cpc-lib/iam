package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record TenantOffboardingJobRow(
        long id,
        long tenantId,
        String status,
        String reason,
        int coolingDays,
        Instant coolingEndsAt,
        String exportSnapshotJson,
        long requestedBy,
        Long erasedBy,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
