package cc.ivera.iam.file.infrastructure.persistence;

import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Atomic conditional-UPDATE quota enforcement against {@code iam_file_tenant_quota} (DEF-119).
 */
public final class JdbcTenantQuotaEnforcementAdapter implements TenantQuotaEnforcementPort {

    private final FilePersistenceMapper mapper;
    private final Clock clock;

    public JdbcTenantQuotaEnforcementAdapter(FilePersistenceMapper mapper, Clock clock) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    @Override
    public void reserveForUpload(long tenantId, long bytes) {
        if (bytes <= 0) {
            return;
        }
        if (mapper.countTenantQuota(tenantId) == 0) {
            return;
        }
        int updated = mapper.reserveTenantQuota(tenantId, bytes, Instant.now(clock));
        if (updated == 0) {
            throw new IllegalStateException("IAM_FILE_QUOTA_EXCEEDED: tenant storage quota or max file size exceeded");
        }
    }

    @Override
    public void commitReserved(long tenantId, long bytes) {
        if (bytes <= 0) {
            return;
        }
        mapper.commitReservedTenantQuota(tenantId, bytes, Instant.now(clock));
    }

    @Override
    public void commitInstant(long tenantId, long bytes) {
        if (bytes <= 0) {
            return;
        }
        if (mapper.countTenantQuota(tenantId) == 0) {
            return;
        }
        int updated = mapper.commitInstantTenantQuota(tenantId, bytes, Instant.now(clock));
        if (updated == 0) {
            throw new IllegalStateException("IAM_FILE_QUOTA_EXCEEDED: tenant storage quota or max file size exceeded");
        }
    }

    @Override
    public void releaseReservation(long tenantId, long bytes) {
        if (bytes <= 0) {
            return;
        }
        mapper.releaseQuotaReservation(tenantId, bytes, Instant.now(clock));
    }

    @Override
    public void releaseUsed(long tenantId, long bytes) {
        if (bytes <= 0) {
            return;
        }
        mapper.releaseUsedTenantQuota(tenantId, bytes, Instant.now(clock));
    }
}
