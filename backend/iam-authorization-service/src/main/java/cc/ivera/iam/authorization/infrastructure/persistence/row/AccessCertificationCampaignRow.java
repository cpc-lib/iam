package cc.ivera.iam.authorization.infrastructure.persistence.row;

import java.time.Instant;

public record AccessCertificationCampaignRow(
        long id,
        long tenantId,
        String campaignName,
        String description,
        String status,
        Instant dueAt,
        long createdBy,
        Long closedBy,
        Instant closedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
