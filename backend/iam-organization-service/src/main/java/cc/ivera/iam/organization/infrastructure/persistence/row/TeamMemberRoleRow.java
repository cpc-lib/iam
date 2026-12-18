package cc.ivera.iam.organization.infrastructure.persistence.row;

import java.time.Instant;

public record TeamMemberRoleRow(
        long id,
        long tenantId,
        long teamId,
        long userId,
        long teamRoleId,
        String status,
        Instant startTime,
        Instant expireTime,
        long version) {
}
