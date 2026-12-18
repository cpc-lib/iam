package cc.ivera.iam.authorization.domain.model;

import java.time.Instant;
import java.util.Objects;

public record AccessCertificationItem(
        long id,
        long tenantId,
        long campaignId,
        long roleId,
        long permissionId,
        String resourceCode,
        String operationCode,
        String decision,
        Long reviewerId,
        String reviewComment,
        Instant reviewedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static final String DECISION_PENDING = "PENDING";
    public static final String DECISION_KEEP = "KEEP";
    public static final String DECISION_REVOKE = "REVOKE";

    public AccessCertificationItem {
        if (id <= 0 || tenantId <= 0 || campaignId <= 0 || roleId <= 0 || permissionId <= 0) {
            throw new IllegalArgumentException("identifiers must be positive");
        }
        Objects.requireNonNull(resourceCode, "resourceCode must not be null");
        Objects.requireNonNull(operationCode, "operationCode must not be null");
        Objects.requireNonNull(decision, "decision must not be null");
    }
}
