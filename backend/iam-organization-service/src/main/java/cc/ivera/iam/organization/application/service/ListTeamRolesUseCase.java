package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.port.out.TeamRoleRepository;
import cc.ivera.iam.organization.domain.model.TeamRole;

import java.util.List;
import java.util.Objects;

/**
 * Lists persisted team roles for a team within a tenant (DEF-178).
 */
public class ListTeamRolesUseCase {

    private final TeamRoleRepository teamRoleRepository;

    public ListTeamRolesUseCase(TeamRoleRepository teamRoleRepository) {
        this.teamRoleRepository = Objects.requireNonNull(teamRoleRepository);
    }

    public List<TeamRole> list(long tenantId, long teamId) {
        if (tenantId <= 0 || teamId <= 0) {
            throw new IllegalArgumentException("tenantId and teamId must be positive");
        }
        return teamRoleRepository.listByTeam(tenantId, teamId);
    }
}
