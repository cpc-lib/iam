package cc.ivera.iam.audit.domain.model;

import java.util.Objects;

/**
 * Per-tenant head of the audit hash chain (spec §14.2.7). The anchor is locked
 * row-by-row ({@code SELECT ... FOR UPDATE}) inside the write transaction so a
 * tenant's chain extends strictly serially.
 */
public record AuditChainAnchor(long tenantId, String lastDigest, long lastLogId, long version) {

    public AuditChainAnchor {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        Objects.requireNonNull(lastDigest, "lastDigest must not be null");
        if (lastDigest.isBlank()) {
            throw new IllegalArgumentException("lastDigest must not be blank");
        }
        if (lastLogId <= 0) {
            throw new IllegalArgumentException("lastLogId must be positive");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
    }
}
