package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public class JdbcTenantRepository implements TenantRepository {

    private static final String PENDING_REVOCATION = "PENDING";

    private final IdentityPersistenceMapper mapper;

    public JdbcTenantRepository(IdentityPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Tenant save(Tenant tenant) {
        int updated = mapper.insertTenant(
                tenant.id(),
                tenant.tenantCode(),
                tenant.tenantName(),
                tenant.status().name(),
                tenant.version(),
                Instant.now());
        if (updated != 1) {
            throw new IllegalStateException("tenant insert did not affect exactly one row");
        }
        return tenant;
    }

    @Override
    public Optional<Tenant> findById(long tenantId) {
        return Optional.ofNullable(mapper.selectTenantById(tenantId));
    }

    @Override
    public Optional<Tenant> findByCode(String tenantCode) {
        return Optional.ofNullable(mapper.selectTenantByCode(tenantCode));
    }

    @Override
    public java.util.List<Tenant> findAll(String keyword, String status) {
        return mapper.selectTenants(keyword, status);
    }

    @Override
    public void updateStatus(long tenantId, TenantStatus status, Long expectedVersion) {
        Instant now = Instant.now();
        int updated = mapper.updateTenantStatus(
                tenantId,
                status.name(),
                expectedVersion,
                now);
        if (updated != 1) {
            throw new IllegalStateException("tenant status update conflict");
        }
    }

    @Override
    public void updateName(long tenantId, String tenantName, Long expectedVersion) {
        int updated = mapper.updateTenantName(
                tenantId,
                tenantName,
                expectedVersion,
                Instant.now());
        if (updated != 1) {
            throw new IllegalStateException("tenant name update conflict");
        }
    }

    @Override
    public boolean isSessionRevocationPending(long tenantId) {
        return PENDING_REVOCATION.equals(mapper.selectTenantSessionRevocationStatus(tenantId));
    }

    @Override
    public void markSessionRevocationCompleted(long tenantId) {
        mapper.markTenantSessionRevocationCompleted(tenantId, Instant.now());
    }

    @Override
    public java.util.List<Long> findPendingSessionRevocationTenantIds(int limit) {
        return mapper.selectPendingSessionRevocationTenantIds(limit);
    }
}
