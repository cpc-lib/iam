package cc.ivera.iam.authorization.infrastructure.persistence.row;

import java.time.Instant;

public record AccessCertificationItemRow(
        long id,
        long tenantId,
        long campaignId,
        long roleId,
        long permissionId,
        String resourceCode,
        String operationCode,
        String decision,
        Long reviewerId,
        String reviewComment,
        Instant reviewedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
