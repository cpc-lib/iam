package cc.ivera.iam.organization.interfaces.rest.dto;

import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.organization.domain.model.TeamRole;

import java.time.Instant;

/**
 * Persisted team role response DTO. 64-bit IDs serialize as decimal strings.
 */
public record TeamRoleDto(
        String id,
        String tenantId,
        String teamId,
        String roleCode,
        String roleName,
        String description,
        String status,
        @NumericLong long version,
        Instant createdAt,
        Instant updatedAt) {

    public static TeamRoleDto fromDomain(TeamRole role) {
        return new TeamRoleDto(
                String.valueOf(role.id()),
                String.valueOf(role.tenantId()),
                String.valueOf(role.teamId()),
                role.roleCode(),
                role.roleName(),
                role.description(),
                role.status().name(),
                role.version(),
                role.createdAt(),
                role.updatedAt());
    }
}
