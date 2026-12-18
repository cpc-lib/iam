package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.LeaveRequestRepository;
import cc.ivera.iam.identity.domain.model.LeaveRequest;
import cc.ivera.iam.identity.domain.model.LeaveRequestStatus;
import cc.ivera.iam.identity.domain.model.LeaveType;
import cc.ivera.iam.identity.domain.service.WorkingDaysCalculator;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

public class LeaveRequestUseCase {

    private final LeaveRequestRepository leaveRequestRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public LeaveRequestUseCase(
            LeaveRequestRepository leaveRequestRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.leaveRequestRepository = Objects.requireNonNull(leaveRequestRepository, "leaveRequestRepository must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Transactional
    public LeaveRequest submit(
            long tenantId,
            long applicantUserId,
            Long applicantDepartmentId,
            LeaveType leaveType,
            LocalDate startDate,
            LocalDate endDate,
            String reason) {
        if (tenantId <= 0 || applicantUserId <= 0) {
            throw new IllegalArgumentException("tenantId and applicantUserId must be positive");
        }
        Objects.requireNonNull(leaveType, "leaveType must not be null");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("reason must not be blank");
        }
        String trimmedReason = reason.trim();
        if (trimmedReason.length() > 512) {
            throw new IllegalArgumentException("reason must not exceed 512 characters");
        }

        int workingDays = WorkingDaysCalculator.calculate(startDate, endDate);
        if (workingDays <= 0) {
            throw new IllegalArgumentException("Leave date range must include at least 1 working day (Mon-Fri)");
        }

        Instant now = clock.instant();
        LeaveRequest request = new LeaveRequest(
                idGenerator.nextId(),
                tenantId,
                applicantUserId,
                applicantDepartmentId,
                leaveType,
                startDate,
                endDate,
                workingDays,
                trimmedReason,
                LeaveRequestStatus.PENDING_APPROVAL,
                1L,
                now,
                now);
        return leaveRequestRepository.save(request);
    }

    public LeaveRequest getDetail(long tenantId, long id) {
        return leaveRequestRepository.findById(tenantId, id)
                .orElseThrow(() -> new IllegalArgumentException("Leave request not found: " + id));
    }

    public LeaveRequestPage list(
            long tenantId,
            Long applicantUserId,
            LeaveRequestStatus status,
            int page,
            int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, pageSize));
        int offset = (safePage - 1) * safeSize;
        List<LeaveRequest> items = leaveRequestRepository.list(tenantId, applicantUserId, status, offset, safeSize);
        long total = leaveRequestRepository.count(tenantId, applicantUserId, status);
        return new LeaveRequestPage(items, total, safePage, safeSize);
    }

    @Transactional
    public LeaveRequest cancel(long tenantId, long id, long actorUserId) {
        LeaveRequest current = getDetail(tenantId, id);
        if (current.applicantUserId() != actorUserId) {
            throw new IllegalStateException("Only the applicant can cancel this leave request");
        }
        if (current.status() != LeaveRequestStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Only pending leave requests can be cancelled");
        }
        boolean updated = leaveRequestRepository.updateStatus(
                tenantId,
                id,
                LeaveRequestStatus.CANCELLED,
                current.version());
        if (!updated) {
            throw new IllegalStateException("Concurrent modification on leave request: " + id);
        }
        return getDetail(tenantId, id);
    }

    /**
     * Callback entry point invoked when the decoupled workflow/approval engine reaches a terminal decision.
     * Enforces Separation of Duties (SoD): the applicant cannot approve or reject their own leave request.
     */
    @Transactional
    public LeaveRequest applyApprovalResult(long tenantId, long id, long actorUserId, LeaveRequestStatus targetStatus) {
        if (targetStatus != LeaveRequestStatus.APPROVED && targetStatus != LeaveRequestStatus.REJECTED) {
            throw new IllegalArgumentException("Approval result must be APPROVED or REJECTED");
        }
        LeaveRequest current = getDetail(tenantId, id);
        if (current.applicantUserId() == actorUserId) {
            throw new IllegalStateException("Applicant cannot approve or reject their own leave request");
        }
        if (current.status() != LeaveRequestStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Leave request is already finalized: " + current.status());
        }
        boolean updated = leaveRequestRepository.updateStatus(
                tenantId,
                id,
                targetStatus,
                current.version());
        if (!updated) {
            throw new IllegalStateException("Concurrent modification on leave request: " + id);
        }
        return getDetail(tenantId, id);
    }

    public record LeaveRequestPage(List<LeaveRequest> items, long total, int page, int pageSize) {
    }
}
