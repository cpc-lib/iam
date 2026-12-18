package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AuditRetentionPolicyRepository {

    Optional<AuditRetentionPolicy> findByTenant(long tenantId);

    List<AuditRetentionPolicy> findAll();

    /**
     * Upserts the policy with optimistic concurrency: a row whose stored
     * version differs from {@code policy.version()} is neither overwritten nor
     * re-inserted.
     */
    void save(AuditRetentionPolicy policy);

    /** Deletes at most {@code limit} rows older than {@code cutoff}; returns the deleted count. */
    int deleteExpiredBatch(long tenantId, Instant cutoff, int limit);
}
