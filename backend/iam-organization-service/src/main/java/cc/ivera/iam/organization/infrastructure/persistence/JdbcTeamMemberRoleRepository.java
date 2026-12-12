package cc.ivera.iam.organization.infrastructure.persistence;

import cc.ivera.iam.organization.application.port.out.TeamMemberRoleRepository;
import cc.ivera.iam.organization.domain.model.TeamMemberRole;
import cc.ivera.iam.organization.domain.model.TeamMemberRoleStatus;
import cc.ivera.iam.organization.infrastructure.persistence.mapper.OrganizationPersistenceMapper;
import cc.ivera.iam.organization.infrastructure.persistence.mapper.OrganizationPersistenceMapper.TeamMemberRoleRow;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public class JdbcTeamMemberRoleRepository implements TeamMemberRoleRepository {

    private final OrganizationPersistenceMapper mapper;

    public JdbcTeamMemberRoleRepository(OrganizationPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public TeamMemberRole save(TeamMemberRole teamMemberRole) {
        int updated = mapper.insertTeamMemberRole(
                teamMemberRole.id(),
                teamMemberRole.tenantId(),
                teamMemberRole.teamId(),
                teamMemberRole.userId(),
                teamMemberRole.teamRoleId(),
                teamMemberRole.startTime(),
                teamMemberRole.expireTime(),
                Instant.now());
        if (updated != 1) {
            throw new IllegalStateException("team_member_role insert did not affect exactly one row");
        }
        return teamMemberRole;
    }

    @Override
    public Optional<TeamMemberRole> findActive(long tenantId, long teamId, long userId, long teamRoleId) {
        return Optional.ofNullable(mapper.findActiveTeamMemberRole(tenantId, teamId, userId, teamRoleId))
                .map(JdbcTeamMemberRoleRepository::toDomain);
    }

    private static TeamMemberRole toDomain(TeamMemberRoleRow row) {
        return new TeamMemberRole(
                row.id(),
                row.tenantId(),
                row.teamId(),
                row.userId(),
                row.teamRoleId(),
                TeamMemberRoleStatus.valueOf(row.status()),
                row.startTime(),
                row.expireTime(),
                row.version());
    }
}
