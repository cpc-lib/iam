package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;
import java.time.LocalDate;

public record LeaveRequestRow(
        long id,
        long tenantId,
        long applicantUserId,
        Long applicantDepartmentId,
        String leaveType,
        LocalDate startDate,
        LocalDate endDate,
        int workingDays,
        String reason,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
