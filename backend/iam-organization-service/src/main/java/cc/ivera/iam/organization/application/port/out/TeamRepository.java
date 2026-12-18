package cc.ivera.iam.organization.application.port.out;

import cc.ivera.iam.organization.domain.model.Team;

import java.util.List;
import java.util.Optional;

public interface TeamRepository {

    Team save(Team team);

    Optional<Team> findById(long tenantId, long teamId);

    Optional<Team> findByCode(long tenantId, String teamCode);

    default List<Team> listByTenant(long tenantId) {
        return List.of();
    }

    void moveTeam(long tenantId, long teamId, Long newParentTeamId, long expectedVersion);

    default void moveTeamWithPath(
            long tenantId,
            long teamId,
            Long newParentTeamId,
            String oldPathPrefix,
            String newPathPrefix,
            int newDepth,
            int depthDelta,
            long expectedVersion) {
        moveTeam(tenantId, teamId, newParentTeamId, expectedVersion);
    }
}
