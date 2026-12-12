package cc.ivera.iam.organization.application.model;

import cc.ivera.iam.organization.domain.model.TeamRoleStatus;

public record CreateTeamRoleResult(
        long teamRoleId,
        TeamRoleStatus status,
        long version) {
}
