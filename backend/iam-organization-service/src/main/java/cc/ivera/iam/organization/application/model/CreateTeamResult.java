package cc.ivera.iam.organization.application.model;

import cc.ivera.iam.organization.domain.model.TeamStatus;

public record CreateTeamResult(
        long teamId,
        TeamStatus status,
        long version) {
}
