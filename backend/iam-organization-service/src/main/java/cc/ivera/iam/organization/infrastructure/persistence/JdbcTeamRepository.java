package cc.ivera.iam.organization.infrastructure.persistence;

import cc.ivera.iam.organization.application.port.out.TeamRepository;
import cc.ivera.iam.organization.domain.model.Team;
import cc.ivera.iam.organization.domain.model.TeamStatus;
import cc.ivera.iam.organization.infrastructure.persistence.mapper.OrganizationPersistenceMapper;
import cc.ivera.iam.organization.infrastructure.persistence.row.TeamRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcTeamRepository implements TeamRepository {

    private final OrganizationPersistenceMapper mapper;

    public JdbcTeamRepository(OrganizationPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Team save(Team team) {
        int updated = mapper.insertTeam(
                team.id(),
                team.tenantId(),
                team.organizationId(),
                team.parentTeamId(),
                team.teamCode(),
                team.teamName(),
                team.materializedPath(),
                team.depth(),
                team.status().name(),
                team.version(),
                Instant.now());
        if (updated != 1) {
            throw new IllegalStateException("team insert did not affect exactly one row");
        }
        return team;
    }

    @Override
    public Optional<Team> findById(long tenantId, long teamId) {
        return Optional.ofNullable(mapper.findTeamById(tenantId, teamId))
                .map(JdbcTeamRepository::toDomain);
    }

    @Override
    public Optional<Team> findByCode(long tenantId, String teamCode) {
        return Optional.ofNullable(mapper.findTeamByCode(tenantId, teamCode))
                .map(JdbcTeamRepository::toDomain);
    }

    @Override
    public List<Team> listByTenant(long tenantId) {
        return mapper.listTeams(tenantId).stream()
                .map(JdbcTeamRepository::toDomain)
                .toList();
    }

    @Override
    public void moveTeam(long tenantId, long teamId, Long newParentTeamId, long expectedVersion) {
        Team existing = findById(tenantId, teamId)
                .orElseThrow(() -> new IllegalArgumentException("team not found"));
        String newPath = "/" + teamId + "/";
        int newDepth = 0;
        if (newParentTeamId != null) {
            Team parent = findById(tenantId, newParentTeamId)
                    .orElseThrow(() -> new IllegalArgumentException("parent team not found"));
            newPath = parent.materializedPath() + teamId + "/";
            newDepth = parent.depth() + 1;
        }
        moveTeamWithPath(
                tenantId,
                teamId,
                newParentTeamId,
                existing.materializedPath(),
                newPath,
                newDepth,
                newDepth - existing.depth(),
                expectedVersion);
    }

    @Override
    public void moveTeamWithPath(
            long tenantId,
            long teamId,
            Long newParentTeamId,
            String oldPathPrefix,
            String newPathPrefix,
            int newDepth,
            int depthDelta,
            long expectedVersion) {
        Instant now = Instant.now();
        int updated = mapper.moveTeam(
                tenantId, teamId, newParentTeamId, newPathPrefix, newDepth, expectedVersion, now);
        if (updated != 1) {
            throw new IllegalStateException("team move conflict");
        }
        if (oldPathPrefix != null && !oldPathPrefix.equals(newPathPrefix)) {
            mapper.updateTeamDescendantPaths(
                    tenantId, teamId, oldPathPrefix, newPathPrefix, depthDelta, now);
        }
    }

    private static Team toDomain(TeamRow row) {
        return new Team(
                row.id(),
                row.tenantId(),
                row.organizationId(),
                row.parentTeamId(),
                row.teamCode(),
                row.teamName(),
                row.materializedPath(),
                row.depth(),
                TeamStatus.valueOf(row.status()),
                row.version(),
                row.createdAt(),
                row.updatedAt());
    }
}
