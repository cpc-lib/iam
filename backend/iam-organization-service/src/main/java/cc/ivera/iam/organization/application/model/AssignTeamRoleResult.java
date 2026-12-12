package cc.ivera.iam.organization.application.model;

import cc.ivera.iam.organization.domain.model.TeamMemberRoleStatus;

public record AssignTeamRoleResult(
        long teamMemberRoleId,
        TeamMemberRoleStatus status,
        long version) {
}
