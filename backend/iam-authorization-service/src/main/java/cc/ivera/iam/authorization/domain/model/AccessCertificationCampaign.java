package cc.ivera.iam.authorization.domain.model;

import java.time.Instant;
import java.util.Objects;

public record AccessCertificationCampaign(
        long id,
        long tenantId,
        String campaignName,
        String description,
        String status,
        Instant dueAt,
        long createdBy,
        Long closedBy,
        Instant closedAt,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_CLOSED = "CLOSED";

    public AccessCertificationCampaign {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("id and tenantId must be positive");
        }
        Objects.requireNonNull(campaignName, "campaignName must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }

    public boolean isOpen() {
        return STATUS_OPEN.equals(status);
    }
}
