package cc.ivera.iam.audit.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable snapshot of a durably persisted audit row handed to SIEM
 * forwarding (spec §14.2.7). {@code digest} is {@code null} for legacy rows
 * written before the hash chain existed.
 */
public record ForwardedAuditLog(
        long id,
        long tenantId,
        long actorId,
        String action,
        String resourceType,
        long resourceId,
        String detail,
        String traceId,
        Instant createdAt,
        String digest) {

    public ForwardedAuditLog {
        if (id <= 0) {
            throw new IllegalArgumentException("id must be positive");
        }
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (actorId <= 0) {
            throw new IllegalArgumentException("actorId must be positive");
        }
        Objects.requireNonNull(action, "action must not be null");
        Objects.requireNonNull(resourceType, "resourceType must not be null");
        if (resourceId <= 0) {
            throw new IllegalArgumentException("resourceId must be positive");
        }
        Objects.requireNonNull(createdAt, "createdAt must not be null");
    }
}
