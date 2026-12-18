package cc.ivera.iam.organization.interfaces.rest.dto;

import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.organization.domain.model.Team;

import java.time.Instant;

/**
 * Persisted team response DTO. 64-bit IDs serialize as decimal strings.
 */
public record TeamDto(
        String id,
        String tenantId,
        String organizationId,
        String parentTeamId,
        String teamCode,
        String teamName,
        String materializedPath,
        int depth,
        String status,
        @NumericLong long version,
        Instant createdAt,
        Instant updatedAt) {

    public static TeamDto fromDomain(Team team) {
        return new TeamDto(
                String.valueOf(team.id()),
                String.valueOf(team.tenantId()),
                String.valueOf(team.organizationId()),
                team.parentTeamId() == null ? null : String.valueOf(team.parentTeamId()),
                team.teamCode(),
                team.teamName(),
                team.materializedPath(),
                team.depth(),
                team.status().name(),
                team.version(),
                team.createdAt(),
                team.updatedAt());
    }
}
