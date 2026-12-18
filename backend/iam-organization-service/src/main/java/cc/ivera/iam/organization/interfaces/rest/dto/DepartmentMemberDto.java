package cc.ivera.iam.organization.interfaces.rest.dto;

import java.time.Instant;

public record DepartmentMemberDto(
        Long assignmentId,
        long userId,
        String username,
        String displayName,
        String email,
        String phone,
        String status,
        Long departmentId,
        Long positionId,
        String positionName,
        String assignmentType,
        boolean isPrimary,
        Instant effectiveFrom,
        Instant effectiveTo,
        Instant joinedAt
) {
    public DepartmentMemberDto(
            long userId,
            String username,
            String displayName,
            String email,
            String phone,
            String status,
            Long departmentId,
            Long positionId,
            String positionName,
            Instant joinedAt) {
        this(null, userId, username, displayName, email, phone, status,
                departmentId, positionId, positionName, "PRIMARY", true, joinedAt, null, joinedAt);
    }
}
