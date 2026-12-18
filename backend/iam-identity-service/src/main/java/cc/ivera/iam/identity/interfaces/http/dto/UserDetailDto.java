package cc.ivera.iam.identity.interfaces.http.dto;

import cc.ivera.iam.common.web.json.NumericLong;

import java.time.Instant;
import java.util.List;

public record UserDetailDto(
        long id,
        long userId,
        long tenantId,
        String username,
        String displayName,
        String realName,
        String email,
        String phone,
        Long departmentId,
        Long positionId,
        UserAssignmentResponse primaryAssignment,
        List<UserAssignmentResponse> assignments,
        String status,
        @NumericLong long version,
        Instant createdAt,
        Instant updatedAt,
        Boolean isTenantAdmin
) {
    public UserDetailDto {
        assignments = assignments == null ? List.of() : List.copyOf(assignments);
    }

    public UserDetailDto(
            long id,
            long userId,
            long tenantId,
            String username,
            String displayName,
            String realName,
            String email,
            String phone,
            Long departmentId,
            Long positionId,
            String status,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Boolean isTenantAdmin) {
        this(id, userId, tenantId, username, displayName, realName, email, phone,
                departmentId, positionId, null, List.of(), status, version, createdAt, updatedAt, isTenantAdmin);
    }

    public UserDetailDto(
            long id,
            long userId,
            long tenantId,
            String username,
            String displayName,
            String realName,
            String email,
            String phone,
            Long departmentId,
            Long positionId,
            String status,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this(id, userId, tenantId, username, displayName, realName, email, phone,
                departmentId, positionId, null, List.of(), status, version, createdAt, updatedAt, false);
    }
}
