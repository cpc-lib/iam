package cc.ivera.iam.organization.infrastructure.persistence.row;

import java.time.Instant;

public record TeamMemberRow(
        long id,
        long tenantId,
        long teamId,
        long userId,
        String membershipStatus,
        Instant joinedAt,
        Instant leftAt,
        long version) {
}
