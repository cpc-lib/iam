package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.LeaveRequestRepository;
import cc.ivera.iam.identity.domain.model.LeaveRequest;
import cc.ivera.iam.identity.domain.model.LeaveRequestStatus;
import cc.ivera.iam.identity.domain.model.LeaveType;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.LeaveRequestMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.LeaveRequestRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcLeaveRequestRepository implements LeaveRequestRepository {

    private final LeaveRequestMapper mapper;

    public JdbcLeaveRequestRepository(LeaveRequestMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    }

    @Override
    public LeaveRequest save(LeaveRequest leaveRequest) {
        Instant now = leaveRequest.createdAt() != null ? leaveRequest.createdAt() : Instant.now();
        int inserted = mapper.insertLeaveRequest(
                leaveRequest.id(),
                leaveRequest.tenantId(),
                leaveRequest.applicantUserId(),
                leaveRequest.applicantDepartmentId(),
                leaveRequest.leaveType().name(),
                leaveRequest.startDate(),
                leaveRequest.endDate(),
                leaveRequest.workingDays(),
                leaveRequest.reason(),
                leaveRequest.status().name(),
                leaveRequest.version(),
                now);
        if (inserted != 1) {
            throw new IllegalStateException("leave request insert did not affect exactly one row");
        }
        return leaveRequest;
    }

    @Override
    public Optional<LeaveRequest> findById(long tenantId, long id) {
        return Optional.ofNullable(mapper.selectLeaveRequestById(tenantId, id))
                .map(JdbcLeaveRequestRepository::toDomain);
    }

    @Override
    public List<LeaveRequest> list(
            long tenantId,
            Long applicantUserId,
            LeaveRequestStatus status,
            int offset,
            int limit) {
        String statusStr = status == null ? null : status.name();
        return mapper.listLeaveRequests(tenantId, applicantUserId, statusStr, offset, limit)
                .stream()
                .map(JdbcLeaveRequestRepository::toDomain)
                .toList();
    }

    @Override
    public long count(long tenantId, Long applicantUserId, LeaveRequestStatus status) {
        String statusStr = status == null ? null : status.name();
        return mapper.countLeaveRequests(tenantId, applicantUserId, statusStr);
    }

    @Override
    public boolean updateStatus(
            long tenantId,
            long id,
            LeaveRequestStatus status,
            long expectedVersion) {
        int updated = mapper.updateLeaveRequestStatus(
                tenantId,
                id,
                status.name(),
                expectedVersion,
                Instant.now());
        return updated == 1;
    }

    private static LeaveRequest toDomain(LeaveRequestRow row) {
        return new LeaveRequest(
                row.id(),
                row.tenantId(),
                row.applicantUserId(),
                row.applicantDepartmentId(),
                LeaveType.valueOf(row.leaveType()),
                row.startDate(),
                row.endDate(),
                row.workingDays(),
                row.reason(),
                LeaveRequestStatus.valueOf(row.status()),
                row.version(),
                row.createdAt(),
                row.updatedAt());
    }
}
