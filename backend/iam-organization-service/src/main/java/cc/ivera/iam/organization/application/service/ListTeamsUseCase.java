package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.port.out.TeamRepository;
import cc.ivera.iam.organization.domain.model.Team;

import java.util.List;
import java.util.Objects;

/**
 * Lists persisted teams within a tenant (DEF-178 / DEF-181).
 */
public class ListTeamsUseCase {

    private final TeamRepository teamRepository;

    public ListTeamsUseCase(TeamRepository teamRepository) {
        this.teamRepository = Objects.requireNonNull(teamRepository);
    }

    public List<Team> list(long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        return teamRepository.listByTenant(tenantId);
    }
}
