package cc.ivera.iam.identity.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Cross-service JML offboarding handover task (DEF-173 ①/③):
 * tracks handover across organization leader, pending approvals, active shares, and owned files.
 */
public record OffboardingHandoverTask(
        long id,
        long tenantId,
        long departingUserId,
        Long successorUserId,
        String handoverDomain,
        String status,
        String notes,
        Long createdBy,
        Long completedBy,
        Instant completedAt,
        Instant createdAt,
        Instant updatedAt) {

    public static final List<String> STANDARD_DOMAINS =
            List.of("ORG_LEADER", "PENDING_APPROVALS", "ACTIVE_SHARES", "OWNED_FILES");
    public static final Set<String> TERMINAL_STATUSES = Set.of("COMPLETED", "WAIVED");

    public OffboardingHandoverTask {
        if (id <= 0 || tenantId <= 0 || departingUserId <= 0) {
            throw new IllegalArgumentException("handover task identifiers must be positive");
        }
        if (handoverDomain == null || !STANDARD_DOMAINS.contains(handoverDomain)) {
            throw new IllegalArgumentException("unsupported handoverDomain: " + handoverDomain);
        }
    }
}
