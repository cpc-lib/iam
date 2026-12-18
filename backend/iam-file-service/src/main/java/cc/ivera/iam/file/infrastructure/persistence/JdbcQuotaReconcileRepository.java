package cc.ivera.iam.file.infrastructure.persistence;

import cc.ivera.iam.file.application.model.TenantQuotaSnapshot;
import cc.ivera.iam.file.application.port.out.QuotaReconcileRepository;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class JdbcQuotaReconcileRepository implements QuotaReconcileRepository {

    private final FilePersistenceMapper mapper;

    public JdbcQuotaReconcileRepository(FilePersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public List<TenantQuotaSnapshot> findAll() {
        return mapper.findAllTenantQuotas();
    }

    @Override
    public long sumLogicalUsage(long tenantId) {
        return mapper.sumLogicalUsage(tenantId);
    }

    @Override
    public long sumReservedBytes(long tenantId) {
        return mapper.sumReservedBytes(tenantId);
    }

    @Override
    public int adjustQuota(long tenantId, long usedLogicalBytes, long reservedBytes, long expectedVersion) {
        return mapper.adjustQuota(tenantId, usedLogicalBytes, reservedBytes, expectedVersion, Instant.now());
    }
}
