package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record OffboardingHandoverTaskRow(
        long id,
        long tenantId,
        long departingUserId,
        Long successorUserId,
        String handoverDomain,
        String status,
        String notes,
        Long createdBy,
        Long completedBy,
        Instant completedAt,
        Instant createdAt,
        Instant updatedAt) {
}
