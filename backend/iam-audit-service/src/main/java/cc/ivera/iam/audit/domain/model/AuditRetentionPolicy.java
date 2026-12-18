package cc.ivera.iam.audit.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Per-tenant audit retention policy (spec §14.2.7). Tenants without a policy
 * are never purged (Fail-Closed default).
 */
public record AuditRetentionPolicy(
        long tenantId,
        int retentionDays,
        Long updatedBy,
        Instant updatedAt,
        long version) {

    /** DEF-197: Compliance floor aligned with China Cybersecurity Law / MLPS 2.0 Level 3 (>= 180 days). */
    public static final int MIN_RETENTION_DAYS = 180;
    public static final int MAX_RETENTION_DAYS = 3650;

    public AuditRetentionPolicy {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (retentionDays < MIN_RETENTION_DAYS || retentionDays > MAX_RETENTION_DAYS) {
            throw new IllegalArgumentException(
                    "retentionDays must be between " + MIN_RETENTION_DAYS + " and " + MAX_RETENTION_DAYS);
        }
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
    }
}
