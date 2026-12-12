package cc.ivera.iam.organization.application.model;

import cc.ivera.iam.organization.domain.model.TeamMemberStatus;

public record AddTeamMemberResult(
        long teamMemberId,
        TeamMemberStatus membershipStatus,
        long version) {
}
