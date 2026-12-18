package cc.ivera.iam.audit.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Read projection of one {@code iam_audit_log} row for hash-chain
 * verification: every field required to recompute the digest plus the stored
 * {@code prev_digest}/{@code digest} pair. Both digests are {@code null} for
 * legacy rows written before the chain existed.
 */
public record AuditChainRow(
        long id,
        long tenantId,
        long actorId,
        String action,
        String resourceType,
        long resourceId,
        String detail,
        String traceId,
        Instant createdAt,
        String sourceService,
        Long sourceEventId,
        String prevDigest,
        String digest) {

    public AuditChainRow {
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
