package cc.ivera.iam.audit.application.service;

import cc.ivera.iam.audit.application.port.out.AuditRetentionPolicyRepository;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Upserts the caller tenant's audit retention policy (spec §14.2.7). Updates
 * advance the stored version by one via compare-and-set; a concurrent writer
 * surfaces as a conflict instead of being silently overwritten.
 */
public final class UpdateAuditRetentionPolicyUseCase {

    private final AuditRetentionPolicyRepository repository;
    private final Clock clock;

    public UpdateAuditRetentionPolicyUseCase(AuditRetentionPolicyRepository repository, Clock clock) {
        this.repository = Objects.requireNonNull(repository);
        this.clock = Objects.requireNonNull(clock);
    }

    public AuditRetentionPolicy update(long tenantId, int retentionDays, long updatedBy) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (updatedBy <= 0) {
            throw new IllegalArgumentException("updatedBy must be positive");
        }
        Instant now = Instant.now(clock);
        Optional<AuditRetentionPolicy> existing = repository.findByTenant(tenantId);
        AuditRetentionPolicy desired = new AuditRetentionPolicy(
                tenantId,
                retentionDays,
                updatedBy,
                now,
                existing.map(AuditRetentionPolicy::version).orElse(0L));
        repository.save(desired);
        return repository.findByTenant(tenantId).orElse(desired);
    }
}
