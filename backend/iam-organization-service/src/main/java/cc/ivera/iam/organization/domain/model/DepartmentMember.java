package cc.ivera.iam.organization.domain.model;

import java.time.Instant;

public record DepartmentMember(
        Long assignmentId,
        long userId,
        long tenantId,
        String username,
        String displayName,
        String email,
        String phone,
        String status,
        Long departmentId,
        Long positionId,
        String positionName,
        String assignmentType,
        boolean primary,
        Instant effectiveFrom,
        Instant effectiveTo,
        Instant joinedAt
) {
    public DepartmentMember(
            long userId,
            long tenantId,
            String username,
            String displayName,
            String email,
            String phone,
            String status,
            Long departmentId,
            Long positionId,
            String positionName,
            Instant joinedAt) {
        this(null, userId, tenantId, username, displayName, email, phone, status,
                departmentId, positionId, positionName, "PRIMARY", true, joinedAt, null, joinedAt);
    }
}
