package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.LeaveRequest;
import cc.ivera.iam.identity.domain.model.LeaveRequestStatus;

import java.util.List;
import java.util.Optional;

public interface LeaveRequestRepository {

    LeaveRequest save(LeaveRequest leaveRequest);

    Optional<LeaveRequest> findById(long tenantId, long id);

    List<LeaveRequest> list(
            long tenantId,
            Long applicantUserId,
            LeaveRequestStatus status,
            int offset,
            int limit);

    long count(long tenantId, Long applicantUserId, LeaveRequestStatus status);

    boolean updateStatus(
            long tenantId,
            long id,
            LeaveRequestStatus status,
            long expectedVersion);
}
