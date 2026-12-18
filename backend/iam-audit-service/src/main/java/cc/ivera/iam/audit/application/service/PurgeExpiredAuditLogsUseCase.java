package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.AuditRetentionPolicyRepository;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Deletes audit rows past their tenant's retention boundary in bounded batches
 * (spec §14.2.7). Tenants without a retention policy are never touched
 * (Fail-Closed). Returns the total number of deleted rows.
 */
public final class PurgeExpiredAuditLogsUseCase {

    static final int BATCH_LIMIT = 1000;
    static final int MAX_BATCHES_PER_TENANT = 10;

    private final AuditRetentionPolicyRepository repository;
    private final Clock clock;

    public PurgeExpiredAuditLogsUseCase(AuditRetentionPolicyRepository repository, Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
    }

    public long purge() {
        Instant now = Instant.now(clock);
        long totalDeleted = 0;
        for (AuditRetentionPolicy policy : repository.findAll()) {
            Instant cutoff = now.minus(policy.retentionDays(), ChronoUnit.DAYS);
            for (int batch = 0; batch < MAX_BATCHES_PER_TENANT; batch++) {
                int deleted = repository.deleteExpiredBatch(policy.tenantId(), cutoff, BATCH_LIMIT);
                totalDeleted += deleted;
                if (deleted < BATCH_LIMIT) {
                    break;
                }
            }
        }
        return totalDeleted;
    }
}
