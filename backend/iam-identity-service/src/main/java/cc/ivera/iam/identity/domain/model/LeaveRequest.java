package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.time.LocalDate;

public record LeaveRequest(
        long id,
        long tenantId,
        long applicantUserId,
        Long applicantDepartmentId,
        LeaveType leaveType,
        LocalDate startDate,
        LocalDate endDate,
        int workingDays,
        String reason,
        LeaveRequestStatus status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
