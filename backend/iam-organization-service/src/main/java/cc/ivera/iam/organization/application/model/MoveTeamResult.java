package cc.ivera.iam.organization.application.model;

import cc.ivera.iam.organization.domain.model.TeamStatus;

public record MoveTeamResult(
        long teamId,
        TeamStatus status,
        long version) {
}
