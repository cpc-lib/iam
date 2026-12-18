package cc.ivera.iam.audit.infrastructure.persistence;

import cc.ivera.iam.audit.application.port.out.AuditRetentionPolicyRepository;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;
import cc.ivera.iam.audit.infrastructure.persistence.mapper.AuditRetentionPersistenceMapper;
import org.springframework.dao.DuplicateKeyException;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcAuditRetentionPolicyRepository implements AuditRetentionPolicyRepository {

    private final AuditRetentionPersistenceMapper mapper;

    public JdbcAuditRetentionPolicyRepository(AuditRetentionPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Optional<AuditRetentionPolicy> findByTenant(long tenantId) {
        return Optional.ofNullable(mapper.selectPolicyByTenantId(tenantId));
    }

    @Override
    public List<AuditRetentionPolicy> findAll() {
        return mapper.selectAllPolicies();
    }

    @Override
    public void save(AuditRetentionPolicy policy) {
        Objects.requireNonNull(policy, "policy must not be null");
        int updated = mapper.updatePolicyByVersion(
                policy.tenantId(), policy.retentionDays(), policy.updatedBy(),
                policy.updatedAt(), policy.version());
        if (updated == 1) {
            return;
        }
        if (policy.version() > 0) {
            throw new IllegalStateException("audit retention policy was modified concurrently");
        }
        try {
            int inserted = mapper.insertPolicy(
                    policy.tenantId(), policy.retentionDays(), policy.updatedBy(), policy.updatedAt());
            if (inserted != 1) {
                throw new IllegalStateException("audit retention policy insert did not affect exactly one row");
            }
        } catch (DuplicateKeyException exception) {
            throw new IllegalStateException("audit retention policy was created concurrently", exception);
        }
    }

    @Override
    public int deleteExpiredBatch(long tenantId, Instant cutoff, int limit) {
        Objects.requireNonNull(cutoff, "cutoff must not be null");
        return mapper.deleteExpiredBatch(tenantId, cutoff, limit);
    }
}
